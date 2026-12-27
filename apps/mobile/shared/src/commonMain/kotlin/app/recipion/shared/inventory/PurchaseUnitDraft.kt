package app.recipion.shared.inventory

import app.recipion.shared.config.inventoryData
import app.recipion.shared.config.quantityData
import app.recipion.shared.config.withMax
import app.recipion.shared.quantity.findMeasureUnit
import app.recipion.shared.quantity.formatQuantity
import app.recipion.shared.quantity.formatStockAmount
import app.recipion.shared.quantity.parseQuantityInput
import app.recipion.shared.quantity.round6
import app.recipion.shared.quantity.toBaseMeasureUnit
import app.recipion.shared.shopping.InventoryConversion
import app.recipion.shared.shopping.StockUnitCode

// ロットの換算（1個＝110g など）の入力。Web の purchase-unit-draft.ts と同じ決まり。
data class PurchaseUnitDraft(
    // 買った単位の呼び名。
    val label: String = quantityData.genericCountUnit,
    // 1つあたりの量。空なら、換算なし。
    val quantityText: String = "",
    val quantityUnitLabel: String = "g",
) {
    internal fun parse(stock: StockUnit): PurchaseUnitInput {
        val rules = inventoryData.purchaseUnit
        val messages = rules.errorMessages
        val maxLabelLength = inventoryData.maxStockUnitLabelLength

        if (quantityText.isBlank()) return PurchaseUnitInput.Valid(null)

        val typed = parseQuantityInput(quantityText)?.takeIf { it > 0 } ?: return PurchaseUnitInput.Invalid(messages.unreadable)
        val label = label.trim()
        val unit = toBaseMeasureUnit(quantityUnitLabel).trim()
        val isLarger = findMeasureUnit(quantityUnitLabel)?.isLarger == true
        val quantity = if (isLarger) round6(typed * quantityData.largerMeasureFactor) else typed

        return when {
            label.isEmpty() -> PurchaseUnitInput.Invalid(messages.labelRequired)
            unit.isEmpty() -> PurchaseUnitInput.Invalid(messages.quantityUnitRequired)
            !PurchaseUnit(label, quantity, unit).fits(stock) -> PurchaseUnitInput.Invalid(
                messages.notConvertible.replace("{stock}", stock.label).replace("{label}", label).replace("{unit}", unit),
            )
            label.length > maxLabelLength -> PurchaseUnitInput.Invalid(messages.labelTooLong.withMax(maxLabelLength))
            quantity > rules.maxQuantity -> PurchaseUnitInput.Invalid(messages.tooLarge)
            unit.length > maxLabelLength -> PurchaseUnitInput.Invalid(messages.quantityUnitTooLong.withMax(maxLabelLength))
            else -> PurchaseUnitInput.Valid(purchaseUnitOf(label, quantity, unit))
        }
    }

    // いまの換算（「1個＝110g」。換算がなければ「個のまま」）。
    fun summary(stock: StockUnit): String = when (val input = parse(stock)) {
        is PurchaseUnitInput.Invalid -> "入力を確かめてください"
        is PurchaseUnitInput.Valid -> input.unit?.describe() ?: "${stock.label}のまま"
    }
}

internal sealed interface PurchaseUnitInput {
    data class Valid(val unit: PurchaseUnit?) : PurchaseUnitInput

    data class Invalid(val message: String) : PurchaseUnitInput
}

private val massAndVolumeUnits = quantityData.measures.run { listOf(weight.base, volume.base) }

// 1つあたりの量の単位（g・kg・ml・L）。
val purchaseUnitQuantityUnits: List<String> = quantityData.measures.run { listOf(weight.base, weight.larger, volume.base, volume.larger) }

/**
 * 買った単位と換算から、ロットに残す換算を決める。重さ・体積そのもので買ったときと、
 * 「1個＝1個」のように自明なものは、残さない（null）。Web の toPurchaseUnit と同じ決まり。
 */
internal fun purchaseUnitOf(inputUnitCode: String, quantity: Double, quantityUnitLabel: String): PurchaseUnit? {
    val labels = quantityData.inputUnitCodeLabels
    val label = inputUnitCode.trim().let { labels[it] ?: it }
    val isObvious = quantity == 1.0 && label in listOf(quantityUnitLabel, labels["unit"])

    return PurchaseUnit(label, round6(quantity), quantityUnitLabel)
        .takeUnless { label.isEmpty() || quantityUnitLabel.isEmpty() || findMeasureUnit(label) != null || quantity <= 0 || isObvious }
}

// 買い物メモの換算の記憶を、ロットの換算にする。
internal fun InventoryConversion.toPurchaseUnit(unitLabel: String?): PurchaseUnit? =
    purchaseUnitOf(unitLabel ?: inputUnitCode, stockQuantityPerInputUnit, stockUnitLabel)

internal fun PurchaseUnit.describe(): String {
    val code = StockUnitCode.entries.find { it != StockUnitCode.Count && quantityData.defaultStockUnitLabels[it] == quantityUnitLabel }

    return "1$label＝${formatStockAmount(quantity, code ?: StockUnitCode.Count, quantityUnitLabel)}"
}

private val PurchaseUnit.quantityText: String get() = formatQuantity(quantity, allowFractions = false, grouping = false)

// 候補のチップの文字（欄に入る単位のまま。1袋＝1000g）。
fun PurchaseUnit.chipLabel(): String = "1$label＝${formatQuantity(quantity, grouping = false)}$quantityUnitLabel"

fun PurchaseUnit.toDraft() = PurchaseUnitDraft(label, quantityText, quantityUnitLabel)

// 換算が、在庫の量に直せる形か。
internal fun PurchaseUnit.fits(stock: StockUnit): Boolean =
    stock.label in listOf(label, quantityUnitLabel) || quantityUnitLabel in massAndVolumeUnits

// 前の換算の候補。在庫のロット（新しい順）、買い物メモの記憶の順。
internal fun purchaseUnitCandidatesOf(lots: List<InventoryLot>, remembered: List<PurchaseUnit>): List<PurchaseUnit> =
    (lots.sortedByDescending { it.createdAt }.mapNotNull { it.purchaseUnit } + remembered)
        .distinct()
        .take(inventoryData.purchaseUnit.maxCandidates)

// 換算のないときの入力欄。「1ml＝」は換算にならないので、重さ・体積の在庫では「1個＝…ml」から始める。
internal fun StockUnit.emptyPurchaseUnitDraft() =
    if (isMeasured) PurchaseUnitDraft(quantityUnitLabel = label) else PurchaseUnitDraft(label = label)
