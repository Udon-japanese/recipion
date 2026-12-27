package app.recipion.shared.inventory

import app.recipion.shared.itemcategory.inferItemCategory
import app.recipion.shared.quantity.round6
import app.recipion.shared.shopping.InventoryTrackingMode
import app.recipion.shared.shopping.StockUnitCode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import app.recipion.shared.api.gen.InventoryExpiryKind as WireExpiryKind
import app.recipion.shared.api.gen.InventoryListItem as WireInventoryListItem
import app.recipion.shared.api.gen.InventoryLot as WireInventoryLot
import app.recipion.shared.api.gen.InventoryStorage as WireStorage
import app.recipion.shared.api.gen.InventoryTrackingMode as WireTrackingMode

// 在庫の食材。量は、買った（足した）単位ごとのロットで持つ。
data class InventoryItem(
    val id: String,
    // 食材の名前。
    val name: String,
    // ユーザーが付けた呼び名。
    val displayName: String?,
    // 保存したカテゴリ（null なら、名前から推定する）。
    val categoryId: String?,
    // 在庫のあるロット（使う順。サーバーが並べる）。
    val lots: List<InventoryLot>,
    val stockUnitCode: StockUnitCode,
    val stockUnitLabel: String,
    val trackingMode: InventoryTrackingMode,
    // ユーザーが決めた、この食材の保存方法。
    val defaultStorage: InventoryStorage?,
    // 「作った」で入れた、できあがり（作り置き）。同じ名前の材料とは別のもの。
    val isDish: Boolean = false,
    // ユーザーが決めた、この食材の期限の種類。
    val defaultExpiryKind: ExpiryKind? = null,
)

data class InventoryLot(
    val id: String,
    val quantity: Double,
    val storage: InventoryStorage?,
    val expiresOn: String?,
    val expiryKind: ExpiryKind?,
    // 期限が、入力した日付ではなく、目安。
    val isExpiryEstimated: Boolean,
    val createdAt: String,
    // 買った（足した）日。
    val acquiredOn: String,
    // 入れたときの換算（1個＝110g など）。
    val purchaseUnit: PurchaseUnit? = null,
)

@Serializable
data class PurchaseUnit(val label: String, val quantity: Double, val quantityUnitLabel: String)

// 保存したカテゴリがなければ、名前から推定する。
internal val InventoryItem.resolvedCategoryId: String? get() = categoryId ?: inferItemCategory(name)

internal val List<InventoryLot>.totalQuantity: Double get() = round6(sumOf { it.quantity })

internal val InventoryItem.totalQuantity: Double get() = lots.totalQuantity

// サーバーの応答には、アプリがまだ使わない欄もある。
private val wireJson = Json { ignoreUnknownKeys = true }

// サーバーの応答の JSON を、在庫の一覧にする（形が違えば、例外）。
internal fun decodeInventoryItems(body: String): List<InventoryItem> =
    wireJson.decodeFromString<List<WireInventoryListItem>>(body).map { it.toDomain() }

// 控えの JSON の1つの食材を、増減や変更の応答で直す（応答は、一覧の項目と同じ名前の欄で、変わったものを返す）。
internal fun updateItemJson(body: String, itemId: String, response: String): String {
    val changed = wireJson.parseToJsonElement(response).jsonObject

    return mapItemsJson(body) { item -> if (item.inventoryItemId == itemId) JsonObject(item + changed.filterKeys { it in item }) else item }
}

internal fun removeItemJson(body: String, itemId: String): String = mapItemsJson(body) { item -> item.takeIf { it.inventoryItemId != itemId } }

internal fun decodeConsumedQuantity(body: String): Double =
    wireJson.parseToJsonElement(body).jsonObject.getValue("consumedQuantity").jsonPrimitive.double

// items は、戻した食材の ID と、控えを直すための応答。
internal data class UndoneConsumption(val items: List<Item>, val unreturnedProduction: Double) {
    data class Item(val id: String, val body: String)
}

internal fun decodeConsumptionUndo(body: String): UndoneConsumption {
    val response = wireJson.parseToJsonElement(body).jsonObject

    return UndoneConsumption(
        items = response.getValue("items").jsonArray.map { item ->
            UndoneConsumption.Item(item.jsonObject.getValue("inventoryItemId").jsonPrimitive.content, item.toString())
        },
        unreturnedProduction = response.getValue("unreturnedProduction").jsonPrimitive.double,
    )
}

private fun mapItemsJson(body: String, transform: (JsonObject) -> JsonObject?): String =
    JsonArray(wireJson.parseToJsonElement(body).jsonArray.mapNotNull { transform(it.jsonObject) }).toString()

private val JsonObject.inventoryItemId: String? get() = get("inventoryItemId")?.jsonPrimitive?.content

internal fun WireInventoryListItem.toDomain() = InventoryItem(
    id = inventoryItemId,
    name = name,
    displayName = displayName,
    categoryId = categoryId?.value,
    lots = lots.map { it.toDomain() },
    stockUnitCode = when (stockUnitCode) {
        WireInventoryListItem.StockUnitCode.COUNT -> StockUnitCode.Count
        WireInventoryListItem.StockUnitCode.G -> StockUnitCode.Gram
        WireInventoryListItem.StockUnitCode.ML -> StockUnitCode.Milliliter
    },
    stockUnitLabel = stockUnitLabel,
    trackingMode = when (trackingMode) {
        WireTrackingMode.EXACT -> InventoryTrackingMode.Exact
        WireTrackingMode.ESTIMATED -> InventoryTrackingMode.Estimated
        WireTrackingMode.PRESENCE -> InventoryTrackingMode.Presence
    },
    defaultStorage = defaultStorage?.toDomain(),
    isDish = sourceRecipePublicId != null,
    defaultExpiryKind = defaultExpiryKind?.toDomain(),
)

private fun WireInventoryLot.toDomain() = InventoryLot(
    id = id,
    quantity = quantity,
    storage = storage?.toDomain(),
    expiresOn = expiresOn,
    expiryKind = expiryKind?.toDomain(),
    isExpiryEstimated = expirySource == WireInventoryLot.ExpirySource.ESTIMATED,
    createdAt = createdAt,
    acquiredOn = acquiredOn,
    purchaseUnit = purchaseUnit?.let { PurchaseUnit(it.label, it.quantity, it.quantityUnitLabel) },
)

private fun WireExpiryKind.toDomain() = when (this) {
    WireExpiryKind.USE_BY -> ExpiryKind.UseBy
    WireExpiryKind.BEST_BEFORE -> ExpiryKind.BestBefore
    WireExpiryKind.NONE -> ExpiryKind.None
}

private fun WireStorage.toDomain() = when (this) {
    WireStorage.ROOM -> InventoryStorage.Room
    WireStorage.FRIDGE -> InventoryStorage.Fridge
    WireStorage.FREEZER -> InventoryStorage.Freezer
}
