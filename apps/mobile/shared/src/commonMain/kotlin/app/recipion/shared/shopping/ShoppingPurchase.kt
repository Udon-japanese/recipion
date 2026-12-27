package app.recipion.shared.shopping

import app.recipion.shared.config.quantityData
import app.recipion.shared.config.shoppingData
import app.recipion.shared.ingredient.findIngredientCatalogEntry
import app.recipion.shared.ingredient.toMeasuredStockUnit
import app.recipion.shared.inventory.InventoryItem
import app.recipion.shared.inventory.StockUnit
import app.recipion.shared.inventory.fitsStockUnit
import app.recipion.shared.inventory.stockedUnitOf
import app.recipion.shared.quantity.formatAmountForUnit
import app.recipion.shared.quantity.formatQuantity
import app.recipion.shared.quantity.parseQuantityInput
import app.recipion.shared.quantity.round6

// 購入の確定：チェックしたものを購入済みにし、食材は在庫へ送る。

// 日用品は、在庫に入れない。
internal val ShoppingItem.isInventoryTracked: Boolean get() = categoryId != "household"

// 購入を確定する項目。条件つきのメモの中の項目は、条件が決まるまで入れない。
internal fun ShoppingMemoData.checkedItems(): List<ShoppingItem> =
    items.filter { it.status == ShoppingItemStatus.Checked && it.branchId == null }.sortedBy { it.sortOrder }

internal fun ShoppingItem.resolvedConversion(): InventoryConversion? = inventoryConversion ?: inferInventoryConversion(name, unitLabel)

// 在庫に入れる量を聞くか。重さ・体積の単位で買ったものは聞かない。
// 単位なし・袋などは、換算を決められても聞く（「1」が1個か1パックかは、聞かないと分からない）。
internal fun ShoppingItem.needsConversionQuestion(): Boolean =
    inventoryConversion == null && (toMeasuredStockUnit(unitLabel) == null || resolvedConversion() == null)

// よく使う数量のある食材は、在庫の単位が決まっている。
private fun lockedStockUnit(name: String): StockUnitCode? =
    findIngredientCatalogEntry(name)?.takeIf { it.presets.isNotEmpty() }?.stockUnitCode

// 在庫に入れる量の入力（買った1つが、在庫でいくつか）。
data class PurchaseAmountDraft(
    val quantityText: String,
    val unitLabel: String,
    // 量を数えない（あるか、ないかだけ見る）。
    val isPresence: Boolean = false,
    // 選んだチップ（前の買い方・よく使う数量）。欄を直すと外れる。
    val choice: ShoppingAmountChoice? = null,
)

// 選べる単位。g・ml の食材は、その単位だけ。個数の食材は、1個が何gかも選べる。
// unitInUse は、始めの単位（在庫を「枚」で持っている g の食材など）。なければ足す。
fun listPurchaseAmountUnits(itemName: String, unitInUse: String? = null): List<String> {
    val weight = quantityData.measures.weight.let { listOf(it.base, it.larger) }
    val volume = quantityData.measures.volume.let { listOf(it.base, it.larger) }

    val units = when (lockedStockUnit(itemName)) {
        StockUnitCode.Gram -> weight
        StockUnitCode.Milliliter -> volume
        else -> weight + volume + shoppingData.purchaseAmount.countUnits
    }

    return if (unitInUse == null || unitInUse in units) units else units + unitInUse
}

// 個数の食材は「1」と買った単位から、g・ml の食材は、数を空にして始める（1つが何gかは、こちらでは決められない）。
// 在庫に残っている食材は、在庫の単位で聞く（ほかの単位では、在庫に入れられないことがある）。
internal fun initialPurchaseAmount(item: ShoppingItem, stock: StockUnit? = null): PurchaseAmountDraft {
    if (stock != null) return PurchaseAmountDraft(if (stock.label == item.unitLabel?.trim()) "1" else "", stock.label)

    val stockUnit = findIngredientCatalogEntry(item.name)?.stockUnitCode ?: StockUnitCode.Count
    val label = quantityData.defaultStockUnitLabels.getValue(stockUnit)

    return if (stockUnit == StockUnitCode.Count) {
        PurchaseAmountDraft("1", item.unitLabel?.trim()?.ifEmpty { null } ?: label)
    } else {
        PurchaseAmountDraft("", label)
    }
}

fun ShoppingAmountChoice.toPurchaseAmount(): PurchaseAmountDraft? = inventoryConversion?.let {
    PurchaseAmountDraft(
        quantityText = formatQuantity(it.stockQuantityPerInputUnit, grouping = false),
        unitLabel = it.stockUnitLabel,
        isPresence = it.trackingMode == InventoryTrackingMode.Presence,
        choice = this,
    )
}

private fun PurchaseAmountDraft.quantity(): Double? = parseQuantityInput(quantityText)?.takeIf { it.isFinite() && it > 0 }

internal fun PurchaseAmountDraft.errorMessage(): String? {
    val messages = shoppingData.purchaseAmount.errorMessages

    return when {
        choice != null || isPresence -> null
        unitLabel.isBlank() -> messages.unitRequired
        quantity() == null -> messages.quantityRequired
        else -> null
    }
}

// 入力を、項目の換算にする。errorMessage() が null の入力だけに使う。
internal fun PurchaseAmountDraft.applyTo(item: ShoppingItem, now: String): ShoppingItem {
    if (choice != null) {
        return item.copy(
            quantity = choice.quantity,
            unitLabel = choice.unitLabel,
            inventoryConversion = choice.inventoryConversion,
            updatedAt = now,
        )
    }

    val locked = lockedStockUnit(item.name)
    val inputUnitCode = item.unitLabel?.trim()?.ifEmpty { null } ?: "unit"
    val label = unitLabel.trim()
    val measured = toMeasuredStockUnit(label)
    val conversion = if (isPresence) {
        val code = locked ?: StockUnitCode.Count

        InventoryConversion(inputUnitCode, code, quantityData.defaultStockUnitLabels.getValue(code), 1.0, InventoryTrackingMode.Presence)
    } else {
        val stockUnitCode = measured?.stockUnitCode ?: StockUnitCode.Count

        InventoryConversion(
            inputUnitCode = inputUnitCode,
            stockUnitCode = stockUnitCode,
            stockUnitLabel = if (measured == null) label else quantityData.defaultStockUnitLabels.getValue(stockUnitCode),
            stockQuantityPerInputUnit = round6(checkNotNull(quantity()) * (measured?.perUnit ?: 1.0)),
            trackingMode = findIngredientCatalogEntry(item.name)?.takeIf { locked != null }?.defaultTrackingMode
                ?: InventoryTrackingMode.Estimated,
        )
    }

    return item.copy(inventoryConversion = conversion, updatedAt = now)
}

// 在庫に入る量の合計（例：600g）。まだ読めないとき・量を数えないときは null。
fun PurchaseAmountDraft.totalLabel(item: ShoppingItem): String? {
    if (isPresence || errorMessage() != null) return null

    val applied = applyTo(item, item.updatedAt)
    val conversion = applied.inventoryConversion ?: return null

    return formatAmountForUnit(applied.quantity * conversion.stockQuantityPerInputUnit, conversion.stockUnitLabel)
}

// 量を聞いている1項目。
data class PurchaseQuestion(
    val item: ShoppingItem,
    val draft: PurchaseAmountDraft,
    val choices: List<ShoppingAmountChoice>,
    // 残っている在庫の単位。
    val stockUnit: StockUnit? = null,
    val errorMessage: String? = null,
) {
    val units: List<String> get() = listPurchaseAmountUnits(item.name, stockUnit?.label)

    internal fun validated(): PurchaseQuestion {
        val error = draft.errorMessage() ?: stockUnit?.takeIf { !draft.applyTo(item, item.updatedAt).fits(it) }
            ?.let { shoppingData.purchaseAmount.errorMessages.stockUnitMismatch.replace("{unit}", it.label) }

        return copy(errorMessage = error)
    }
}

// 換算が決まらないものは、量を聞く方で扱う。
private fun ShoppingItem.fits(stock: StockUnit): Boolean = resolvedConversion()?.let { fitsStockUnit(it, stock) } ?: true

// 残っている在庫の単位に直せないとき、その単位（直せる・在庫がない・換算が決まらないときは null）。
internal fun ShoppingItem.unconvertibleStockUnit(inventory: List<InventoryItem>): StockUnit? =
    inventory.stockedUnitOf(name)?.takeIf { !fits(it) }

internal fun purchaseQuestionOf(item: ShoppingItem, memo: ShoppingMemoData, inventory: List<InventoryItem>): PurchaseQuestion {
    val stock = inventory.stockedUnitOf(item.name)

    return PurchaseQuestion(
        item,
        initialPurchaseAmount(item, stock),
        listAmountChoices(item.name, memo).filter { it.inventoryConversion != null },
        stock,
    )
}

// 購入の確定の途中。
sealed interface PurchaseStep {
    // 確かめる（在庫に入る件数）。
    data class Confirm(val trackedCount: Int) : PurchaseStep

    // 在庫に入れる量を聞く。
    data class AskAmounts(val questions: List<PurchaseQuestion>) : PurchaseStep
}

sealed interface ConfirmPurchaseResult {
    data object Confirmed : ConfirmPurchaseResult

    // 換算の決まらない項目があるので、何も書いていない。
    data class MissingConversion(val items: List<ShoppingItem>) : ConfirmPurchaseResult
}
