package app.recipion.shared.inventory

import app.recipion.shared.api.Loaded
import app.recipion.shared.api.loadOrCached
import app.recipion.shared.config.inventoryData
import app.recipion.shared.config.quantityData
import app.recipion.shared.ingredient.ingredientMemoryKey
import app.recipion.shared.ingredient.normalizeIngredientName
import app.recipion.shared.ingredient.toInputUnitCode
import app.recipion.shared.localdb.DeviceSettingRow
import app.recipion.shared.localdb.InventoryCacheRow
import app.recipion.shared.localdb.LearnedExpiryRow
import app.recipion.shared.localdb.LocalDatabase
import app.recipion.shared.localdb.MeasureUnitPreferenceRow
import app.recipion.shared.localdb.RememberedAmountRow
import app.recipion.shared.quantity.MeasureKind
import app.recipion.shared.quantity.findMeasureUnit
import app.recipion.shared.shopping.OwnerScope
import app.recipion.shared.shopping.InventoryConversion
import app.recipion.shared.shopping.InventoryTrackingMode
import app.recipion.shared.shopping.ShoppingMemoStore
import app.recipion.shared.shopping.StockUnitCode
import app.recipion.shared.shopping.isoTimestampNow
import app.recipion.shared.shopping.nowMillis
import app.recipion.shared.shopping.rememberConversionChange
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerializationException

interface InventoryRemote {
    // 応答の JSON（GET /api/v1/inventory/items）。ログインが ownerScope の人でなければ、サーバーが断る。
    suspend fun fetch(ownerScope: OwnerScope.User): String

    // 応答の JSON（POST /api/v1/inventory/adjustments）。
    suspend fun adjust(adjustment: InventoryAdjustment): String

    // 応答の JSON（変わった欄だけ）。
    suspend fun change(change: InventoryItemChange): String

    // 在庫から消す（POST /api/v1/inventory/items/delete。すでになくても、成功）。
    suspend fun delete(inventoryItemId: String)

    // 在庫に追加する（POST /api/v1/inventory/items）。応答の中身は使わない。
    suspend fun register(ownerScope: OwnerScope.User, registration: InventoryRegistration)

    // 応答の JSON（POST /api/v1/inventory/recipe-consumptions/correct）。
    suspend fun correctConsumption(correction: ConsumptionCorrection): String

    // 応答の JSON（POST /api/v1/inventory/recipe-consumptions/undo）。
    suspend fun undoConsumption(undo: ConsumptionUndo): String

    // POST /api/v1/inventory/made-recipes/stock。応答の中身は使わない。
    suspend fun stockMadeRecipe(stocking: MadeRecipeStocking)
}

private const val GROUP_BY_KEY = "inventory.groupBy"
private const val HIDE_OUT_OF_STOCK_KEY = "inventory.hideOutOfStock"

// 在庫の一覧の見せ方。
data class InventoryListSettings(val by: InventoryGroupBy = InventoryGroupBy.Zone, val hideOutOfStock: Boolean = false)

// 在庫の一覧を読み、増減する。読めたら端末に控え、読めなければ控えを使う。
class InventoryRepository(database: LocalDatabase, private val remote: InventoryRemote) {
    private val dao = database.inventoryCache()
    private val memoryDao = database.amountMemory()
    private val learnedExpiryDao = database.learnedExpiry()
    private val settingsDao = database.deviceSettings()
    private val shoppingMemo = ShoppingMemoStore(database)

    // ログアウトで消したあとに、読み込み中だった一覧を書かない。
    private val mutex = Mutex()

    suspend fun cached(ownerScope: OwnerScope.User): Loaded<List<InventoryItem>>? {
        val row = dao.cache(ownerScope.key) ?: return null

        return try {
            Loaded(decodeInventoryItems(row.payload), cachedAt = row.cachedAt)
        } catch (_: SerializationException) {
            // アプリの更新で、控えの形が合わなくなった。
            null
        }
    }

    suspend fun load(ownerScope: OwnerScope.User, now: String = isoTimestampNow()): Loaded<List<InventoryItem>> = mutex.withLock {
        loadOrCached(cached = { cached(ownerScope) }) {
            val body = remote.fetch(ownerScope)
            val items = decodeInventoryItems(body)

            dao.putCache(InventoryCacheRow(ownerScope.key, cachedAt = now, payload = body))
            items
        }
    }

    // 増減して、控えも直す。戻り値は、増減したあとの一覧。typed は、次のために覚える、打ったままの量。
    internal suspend fun adjust(
        ownerScope: OwnerScope.User,
        adjustment: InventoryAdjustment,
        typed: TypedAmount? = null,
    ): List<InventoryItem> = mutex.withLock {
        val adjusted = remote.adjust(adjustment)

        updateCache(ownerScope) { updateItemJson(it, adjustment.inventoryItemId, adjusted) }.also {
            typed?.let { remember(ownerScope, it) }
        }
    }

    // 食材を変えて、控えも直す。戻り値は、変えたあとの一覧。enteredExpiry は、次の目安のために覚える、入れた期限。
    internal suspend fun change(
        ownerScope: OwnerScope.User,
        item: InventoryItem,
        change: InventoryItemChange,
        enteredExpiry: InventoryLotInput? = null,
    ): List<InventoryItem> = mutex.withLock {
        val changed = remote.change(change)

        updateCache(ownerScope) { updateItemJson(it, item.id, changed) }.also {
            enteredExpiry?.let { learnExpiry(ownerScope, item.name, it) }
        }
    }

    internal suspend fun delete(ownerScope: OwnerScope.User, itemId: String): List<InventoryItem> = mutex.withLock {
        remote.delete(itemId)
        updateCache(ownerScope) { removeItemJson(it, itemId) }
    }

    private suspend fun updateCache(ownerScope: OwnerScope.User, transform: (String) -> String): List<InventoryItem> {
        // 控えがないのは、ログアウトで消したあとだけ。
        val row = dao.cache(ownerScope.key) ?: return emptyList()
        val payload = transform(row.payload)
        // 読めない応答は、控えに書かない。
        val items = decodeInventoryItems(payload)

        dao.putCache(row.copy(payload = payload))

        return items
    }

    // 「つくった！」で引いた量を直して、控えも直す。戻り値は、直したあとの、引いた量。
    internal suspend fun correctConsumption(ownerScope: OwnerScope.User, correction: ConsumptionCorrection): Double = mutex.withLock {
        val body = remote.correctConsumption(correction)

        updateCache(ownerScope) { updateItemJson(it, correction.inventoryItemId, body) }
        decodeConsumedQuantity(body)
    }

    // 「つくった！」で引いた分を戻して、控えも直す。戻り値は、すでに使っていて減らせなかった、できあがりの回分。
    internal suspend fun undoConsumption(ownerScope: OwnerScope.User, undo: ConsumptionUndo): Double = mutex.withLock {
        val undone = decodeConsumptionUndo(remote.undoConsumption(undo))

        updateCache(ownerScope) { cache ->
            undone.items.fold(cache) { items, item -> updateItemJson(items, item.id, item.body) }
        }
        undone.unreturnedProduction
    }

    // 新しい食材が増えることがあるので、控えは直さない（在庫の画面が読み直す）。
    internal suspend fun stockMadeRecipe(stocking: MadeRecipeStocking) = remote.stockMadeRecipe(stocking)

    // 在庫に追加し、入れた期限を覚える。足したあとの一覧は、呼んだ側が読み直す。
    internal suspend fun register(ownerScope: OwnerScope.User, registration: InventoryRegistration) = mutex.withLock {
        remote.register(ownerScope, registration)
        registration.lot?.let { learnExpiry(ownerScope, registration.ingredientName, it) }
    }

    private suspend fun learnExpiry(ownerScope: OwnerScope.User, ingredientName: String, lot: InventoryLotInput) {
        val days = lot.daysToLearn() ?: return
        val key = ingredientMemoryKey(ingredientName)

        learnedExpiryDao.add(LearnedExpiryRow(ownerScope.key, key, days))
        learnedExpiryDao.trim(ownerScope.key, key, inventoryData.learnedExpiry.maxEntries)
    }

    // 最後に選んだ、一覧の見せ方。
    suspend fun listSettings() = InventoryListSettings(
        by = settingsDao.value(GROUP_BY_KEY)?.let { name -> InventoryGroupBy.entries.find { it.name == name } } ?: InventoryListSettings().by,
        hideOutOfStock = settingsDao.value(HIDE_OUT_OF_STOCK_KEY)?.toBooleanStrictOrNull() ?: InventoryListSettings().hideOutOfStock,
    )

    suspend fun rememberListSettings(settings: InventoryListSettings) {
        settingsDao.put(DeviceSettingRow(GROUP_BY_KEY, settings.by.name))
        settingsDao.put(DeviceSettingRow(HIDE_OUT_OF_STOCK_KEY, "${settings.hideOutOfStock}"))
    }

    // 食材ごとの、覚えた日数。
    private suspend fun learnedDays(ownerScope: OwnerScope.User): Map<String, Int?> =
        learnedExpiryDao.entries(ownerScope.key).groupBy({ it.ingredientKey }, { it.days }).mapValues { learnedDaysOf(it.value) }

    // 購入の確定で、食材名から、期限の目安に使う決めごとを引く（通信できないときも使えるように、端末の控えで見る）。
    suspend fun personalExpiries(ownerScope: OwnerScope.User): (String) -> PersonalExpiry {
        val items = cached(ownerScope)?.value.orEmpty()
        val learned = learnedDays(ownerScope)

        return { name -> personalExpiryOf(items.findIngredient(name), learned[ingredientMemoryKey(name)]) }
    }

    private suspend fun remember(ownerScope: OwnerScope.User, typed: TypedAmount) {
        val key = ingredientMemoryKey(typed.ingredientName)

        memoryDao.putAmount(RememberedAmountRow(ownerScope.key, key, typed.unitLabel, typed.amount))
        memoryDao.trimAmounts(ownerScope.key, key, typed.unitLabel, inventoryData.maxRememberedAmounts)
    }

    suspend fun amountMemory(ownerScope: OwnerScope.User, ingredientName: String): AmountMemory {
        val key = ingredientMemoryKey(ingredientName)

        return AmountMemory(
            amounts = memoryDao.amounts(ownerScope.key, key).groupBy({ it.unitLabel }, { it.amount }),
            largerUnits = memoryDao.unitPreferences(ownerScope.key, key)
                .mapNotNull { row -> MeasureKind.entries.find { it.name == row.kind }?.let { it to row.isLarger } }
                .toMap(),
            purchaseUnits = shoppingMemo.read(ownerScope).conversionMemories
                .filter { it.nameKey == normalizeIngredientName(ingredientName) }
                .sortedByDescending { it.usedAt }
                .mapNotNull { it.inventoryConversion.toPurchaseUnit(it.unitLabel) },
            learnedDays = learnedDays(ownerScope)[key],
        )
    }

    // 在庫で決めた換算を、買い物メモの候補にもなるように覚える。
    internal suspend fun rememberPurchaseUnit(
        ownerScope: OwnerScope.User,
        ingredientName: String,
        unit: PurchaseUnit,
        trackingMode: InventoryTrackingMode,
        usedAt: Double = nowMillis(),
    ) {
        val stockUnitCode = quantityData.defaultStockUnitLabels.entries
            .find { it.key != StockUnitCode.Count && it.value == unit.quantityUnitLabel }?.key ?: StockUnitCode.Count
        val conversion = InventoryConversion(toInputUnitCode(unit.label), stockUnitCode, unit.quantityUnitLabel, unit.quantity, trackingMode)

        shoppingMemo.update(ownerScope) { rememberConversionChange(it, ingredientName, unit.label, conversion, quantity = null, usedAt) }
    }

    // 最後に選んだ、重さ・体積の単位を覚える。
    suspend fun rememberUnit(ownerScope: OwnerScope.User, ingredientName: String, unitLabel: String) {
        val measure = findMeasureUnit(unitLabel) ?: return

        memoryDao.putUnitPreference(
            MeasureUnitPreferenceRow(ownerScope.key, ingredientMemoryKey(ingredientName), measure.kind.name, measure.isLarger),
        )
    }

    suspend fun clear(ownerScope: OwnerScope.User) = mutex.withLock {
        dao.deleteCache(ownerScope.key)
        memoryDao.deleteAmounts(ownerScope.key)
        memoryDao.deleteUnitPreferences(ownerScope.key)
        learnedExpiryDao.delete(ownerScope.key)
    }
}
