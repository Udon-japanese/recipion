package app.recipion.shared.recipe

import app.recipion.shared.api.gen.RecipeCookChoice
import app.recipion.shared.api.gen.RecipeCookDeduction
import app.recipion.shared.api.gen.RecipeCookPlan
import app.recipion.shared.api.gen.RecipeCookSkipped
import app.recipion.shared.api.gen.RecipeCookStats
import app.recipion.shared.config.recipeData
import app.recipion.shared.inventory.InventoryItem
import app.recipion.shared.inventory.convertLotUnitAmount
import app.recipion.shared.inventory.listLotAmountUnits
import app.recipion.shared.inventory.stockUnit
import app.recipion.shared.inventory.toDomain
import app.recipion.shared.inventory.totalQuantity
import app.recipion.shared.quantity.formatQuantityInput
import app.recipion.shared.quantity.formatStockAmount
import app.recipion.shared.quantity.initialQuantityInput
import app.recipion.shared.quantity.parseQuantityInput
import app.recipion.shared.shopping.InventoryTrackingMode
import app.recipion.shared.shopping.StockUnitCode
import kotlinx.serialization.Serializable
import kotlin.math.abs

// 「つくった！」：在庫から使った分を引く。何をどれだけ引くかはサーバーが決め（Web と同じ計算）、端末は、決まった分を1つずつ引く。

private const val EPSILON = 1e-9

@Serializable
data class RecipeCookRequest(
    val publicId: String,
    // 見ているできあがりの数（null は、レシピの量）。
    val wantedYield: Double?,
    // リンク先のレシピは、在庫のできあがり（作り置き）があれば、それから使うか。
    val usesMadeStock: Boolean,
)

// つくった記録（POST /api/v1/recipes/cooks）。
@Serializable
data class RecipeCookRecord(val recipePublicId: String, val sourceId: String, val yieldText: String)

// 引いた（引こうとした）1行。
data class CookedRow(
    val id: String,
    val name: String,
    private val deduction: RecipeCookDeduction,
    // 引く先の、引く前の在庫。
    internal val item: InventoryItem,
    // 送り直しても二重に引かないための印。
    internal val transactionId: String,
    val isFailed: Boolean = false,
    // 直したあとの量（在庫の単位）。直していなければ null。
    private val correctedQuantity: Double? = null,
) {
    internal val quantity: Double get() = correctedQuantity ?: deduction.quantity

    val amountText: String get() = if (correctedQuantity == null) deduction.amountText else item.amountText(correctedQuantity)

    val note: String?
        get() = if (correctedQuantity == null) {
            deduction.note
        } else {
            recipeData.cookMessages.corrected.replace("{amount}", item.amountText(deduction.quantity))
        }

    // はじめの量に直したら、直していないのと同じ。
    internal fun corrected(quantity: Double) = copy(correctedQuantity = quantity.takeIf { abs(it - deduction.quantity) > EPSILON })
}

private fun InventoryItem.amountText(quantity: Double): String = formatStockAmount(quantity, stockUnitCode, stockUnitLabel)

// できあがりを在庫に入れる操作。
data class CookProduction(val batches: Double, internal val transactionId: String, val isDone: Boolean = false) {
    val batchesText: String get() = batchesText(batches)
}

private fun batchesText(batches: Double): String = formatStockAmount(batches, StockUnitCode.Count, "")

// 「つくった！」を押したあとの結果。
data class CookOutcome(
    // この操作で引いた・入れた・記録したものの印（まとめて戻すときに使う）。
    internal val sourceId: String,
    val problem: String?,
    internal val yieldText: String,
    internal val rows: List<CookedRow>,
    // 本人が選ぶまで引かない材料。
    val choices: List<RecipeCookChoice>,
    val skipped: List<RecipeCookSkipped>,
    // 選ぶ材料を引くときに使う、引く前の在庫（ID → 食材）。
    private val items: Map<String, InventoryItem>,
    // 在庫に入れないときは null。
    val production: CookProduction? = null,
    val isRecorded: Boolean = false,
    // 1行ずつ戻した、在庫の食材。
    private val returnedItemIds: Set<String> = emptySet(),
    val isUndone: Boolean = false,
    // 元に戻したとき、すでに使っていて減らせなかった、できあがりの回分。
    private val unreturnedProduction: Double = 0.0,
) {
    val failed: List<CookedRow> get() = rows.filter { it.isFailed }
    val deducted: List<CookedRow> get() = rows.filter { !it.isFailed }

    fun isReturned(row: CookedRow): Boolean = row.item.id in returnedItemIds

    // 引いた材料の数（1行ずつ戻した行は、数えない）。
    val deductedCount: Int get() = deducted.count { !isReturned(it) }

    // 1つだけなら、全体の「元に戻す」と同じなので、1行の「戻す」は出さない。
    fun canReturn(row: CookedRow): Boolean = deducted.size > 1 && !isReturned(row)

    // ほかの行と同じ食材から引いた行は、どちらの分か分けられないので、直せない。
    fun canCorrect(row: CookedRow): Boolean =
        !row.isFailed && !isReturned(row) && row.item.trackingMode != InventoryTrackingMode.Presence &&
            deducted.none { it.id != row.id && it.item.id == row.item.id }

    // やり直すボタンの文。やり直すものがなければ null。
    val retryLabel: String?
        get() = when {
            failed.isNotEmpty() -> "引けなかった分をやり直す"
            production?.isDone == false -> "在庫に入れる分をやり直す"
            !isRecorded -> "記録をやり直す"
            else -> null
        }

    val canUndo: Boolean get() = !isUndone && (deductedCount > 0 || production?.isDone == true || isRecorded)

    fun unreturnedNotice(recipeName: String): String? =
        if (unreturnedProduction > 0) {
            recipeData.cookMessages.unreturnedProduction
                .replace("{name}", recipeName)
                .replace("{batches}", batchesText(unreturnedProduction))
        } else {
            null
        }

    internal fun withRow(id: String, change: (CookedRow) -> CookedRow) = copy(rows = rows.map { if (it.id == id) change(it) else it })

    internal fun returned(itemIds: Collection<String>) = copy(returnedItemIds = returnedItemIds + itemIds)

    internal fun undone(unreturned: Double) = copy(isUndone = true, unreturnedProduction = unreturned)

    // 選んだ引く先を、引く行に足す（まだ引いていないので、失敗の扱いにしておく）。
    internal fun choosing(choice: RecipeCookChoice, option: Int, createId: () -> String): CookOutcome =
        copy(
            choices = choices - choice,
            rows = rows + listOfNotNull(cookedRow(choice.id, choice.name, choice.options[option].deduction, items, createId)),
        )
}

private fun cookedRow(
    id: String,
    name: String,
    deduction: RecipeCookDeduction,
    items: Map<String, InventoryItem>,
    createId: () -> String,
): CookedRow? = items[deduction.inventoryItemId]?.let { CookedRow(id, name, deduction, it, createId(), isFailed = true) }

// 引く前の結果。どの行もまだ引いていないので、失敗の扱いで始め、引けたら外す。
internal fun RecipeCookPlan.start(publicId: String, putsInStock: Boolean, createId: () -> String): CookOutcome {
    val items = stockItems.associate { item -> item.toDomain().let { it.id to it } }

    return CookOutcome(
        // サーバーは、記録のときに、レシピの ID で始まる印だけを受け付ける。
        sourceId = "$publicId:${createId()}",
        problem = problem,
        yieldText = yieldText,
        rows = rows.mapNotNull { cookedRow(it.id, it.name, it.deduction, items, createId) },
        choices = choices,
        skipped = skipped,
        items = items,
        production = if (putsInStock) CookProduction(batches, createId()) else null,
    )
}

// 引いた量を直す欄。
data class CookCorrection(
    internal val row: CookedRow,
    val unitLabel: String = row.item.stockUnitLabel,
    val quantityText: String = formatQuantityInput(row.quantity),
    val errorMessage: String? = null,
) {
    val rowId: String get() = row.id

    // 在庫の単位と、ロットの換算（1個＝110g）の単位。1つだけなら、選ばせない。
    val unitOptions: List<String>
        get() = row.item.run { listOf(stockUnitLabel) + listLotAmountUnits(lots, stockUnit) }.takeIf { it.size > 1 }.orEmpty()

    fun withUnit(unit: String) = copy(
        unitLabel = unit,
        quantityText = if (unit == row.item.stockUnitLabel) formatQuantityInput(row.quantity) else initialQuantityInput(unit),
        errorMessage = null,
    )

    val isUnchanged: Boolean get() = quantity()?.let { abs(it - row.quantity) <= EPSILON } == true

    // 在庫の単位での量。読めない・直せないときは null。
    internal fun quantity(): Double? {
        val typed = parseQuantityInput(quantityText)?.takeIf { it > 0 } ?: return null

        return if (unitLabel == row.item.stockUnitLabel) typed else convertLotUnitAmount(row.item.lots, typed, unitLabel, row.item.stockUnit)
    }

    internal fun problem(): String? {
        val messages = recipeData.cookMessages
        val quantity = quantity()

        return when {
            (parseQuantityInput(quantityText) ?: 0.0) <= 0 -> messages.invalidQuantity
            quantity == null -> messages.notConvertible.replace("{unit}", unitLabel).replace("{stockUnit}", row.item.stockUnitLabel)
            quantity > row.item.totalQuantity + EPSILON ->
                messages.overStock.replace("{amount}", row.item.run { amountText(totalQuantity) })
            else -> null
        }
    }
}

// 「つくった：3回（最後は2026年11月5日）」。まだつくっていなければ null。
fun RecipeCookStats.label(): String? = lastCookedAt?.takeIf { count > 0 }?.let { "つくった：${count.toInt()}回（最後は${formatRecipeDate(it)}）" }
