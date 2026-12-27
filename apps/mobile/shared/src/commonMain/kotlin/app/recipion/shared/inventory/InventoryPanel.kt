package app.recipion.shared.inventory

import app.recipion.shared.config.inventoryData
import app.recipion.shared.config.quantityData
import app.recipion.shared.quantity.MeasureKind
import app.recipion.shared.quantity.QuantityPreset
import app.recipion.shared.quantity.findMeasureUnit
import app.recipion.shared.quantity.formatQuantity
import app.recipion.shared.quantity.formatQuantityInput
import app.recipion.shared.quantity.formatStockAmount
import app.recipion.shared.quantity.initialQuantityInput
import app.recipion.shared.quantity.parseQuantityInput
import app.recipion.shared.quantity.quantityButtonsOf
import app.recipion.shared.quantity.round6
import app.recipion.shared.quantity.shareQuantityPresets
import app.recipion.shared.quantity.toBaseMeasureUnit
import app.recipion.shared.quantity.toggleMeasureUnit
import app.recipion.shared.shopping.InventoryTrackingMode
import app.recipion.shared.shopping.StockUnitCode

// この端末で覚えている、食材の量の打ち方と期限。
data class AmountMemory(
    // 単位ごとの、前に打った量（新しい順）。
    val amounts: Map<String, List<Double>> = emptyMap(),
    // 重さ・体積で、最後に 1000 倍の単位（kg・L）を選んだか。
    val largerUnits: Map<MeasureKind, Boolean> = emptyMap(),
    // 買い物メモの換算の記憶（新しい順）。
    val purchaseUnits: List<PurchaseUnit> = emptyList(),
    // 前に入れた期限の、買った日からの日数。
    val learnedDays: Int? = null,
) {
    // 最後に選んだ方の単位にする（g → kg など）。
    fun preferredUnit(unitLabel: String): String {
        val measure = findMeasureUnit(unitLabel) ?: return unitLabel

        return if (largerUnits[measure.kind] in listOf(null, measure.isLarger)) unitLabel else measure.counterpart
    }
}

// 開いている食材のパネル。
data class InventoryPanel(
    val item: InventoryItem,
    val memory: AmountMemory = AmountMemory(),
    // 打っている単位（在庫の単位か、ロットの換算の単位。g・ml なら kg・L のこともある）。
    val unitLabel: String = memory.preferredUnit(item.stockUnitLabel),
    val quantityText: String = initialQuantityInput(unitLabel),
    // 「今ある分」・割合のチップで入れた文字（そのまま押したら、打った量として覚えない）。
    private val fixedText: String? = null,
    // 食材を変えるフォーム。開いている間は、量の代わりに出す。
    val form: InventoryItemForm? = null,
    val isRunning: Boolean = false,
    val errorMessage: String? = null,
) {
    // 呼び名を付けていたら、「呼び名（食材の名前）」。
    val title: String get() = item.displayName?.let { "$it（${item.name}）" } ?: item.name

    // 増減する分。入れた分を直している間は、その分だけ。
    private val editingLot: InventoryLot? get() = (form as? InventoryItemForm.EditLot)?.lot

    private val lots: List<InventoryLot> get() = editingLot?.let(::listOf) ?: item.lots

    val total: Double get() = lots.totalQuantity

    val isPresence: Boolean get() = item.trackingMode == InventoryTrackingMode.Presence

    val stockLabel: String get() = amountLabelOf(lots)

    // 「3個（330g）」。打っている単位が在庫の単位でなければ、その単位での量も書く。
    internal fun amountLabelOf(lots: List<InventoryLot>): String {
        val label = stockQuantityLabel(lots.totalQuantity, item.trackingMode, item.stockUnitCode, item.stockUnitLabel)
        val converted = if (isStockUnit) null else lotsQuantityInUnit(lots, baseUnitLabel, item.stockUnit)

        return label + converted?.let { "（${formatStockAmount(it, unitCode, baseUnitLabel)}）" }.orEmpty()
    }

    // 換算の候補。
    val purchaseUnitCandidates: List<PurchaseUnit> get() = purchaseUnitCandidatesOf(item.lots, memory.purchaseUnits)

    // kg・L は、g・ml と同じ単位として扱う。
    val baseUnitLabel: String get() = toBaseMeasureUnit(unitLabel)

    // 選べる単位（在庫の単位と、ロットの換算の単位）。在庫の単位だけなら空。
    val unitOptions: List<String>
        get() = listLotAmountUnits(lots, item.stockUnit).let { if (it.isEmpty()) it else listOf(item.stockUnitLabel) + it }

    // 買い足すのは、在庫の単位だけ。
    val isStockUnit: Boolean get() = baseUnitLabel == item.stockUnitLabel

    // 押すと切り替わる単位（g ⇄ kg・ml ⇄ L）。ほかの単位は null。
    val toggledUnitLabel: String? get() = toggleMeasureUnit(unitLabel)

    private val unitCode: StockUnitCode
        get() = when {
            isStockUnit -> item.stockUnitCode
            baseUnitLabel == "g" -> StockUnitCode.Gram
            baseUnitLabel == "ml" -> StockUnitCode.Milliliter
            else -> StockUnitCode.Count
        }

    private val unitScale: Double
        get() = if (findMeasureUnit(unitLabel)?.isLarger == true) quantityData.largerMeasureFactor.toDouble() else 1.0

    // 「今ある分」と、その半分・1/3・1/4。換算の単位では、ロットごとに量が違うので出さない。
    val fixedPresets: List<QuantityPreset>
        get() = if (isStockUnit && total > 0) {
            listOf(QuantityPreset("今ある分", formatQuantityInput(total / unitScale))) + shareQuantityPresets(total, unitLabel)
        } else {
            emptyList()
        }

    // 前に打った量。上と同じ量になるものは、重ねて出さない。
    val rememberedPresets: List<QuantityPreset>
        get() {
            val fixedQuantities = fixedPresets.map { parseQuantityInput(it.text) }

            return memory.amounts[unitLabel].orEmpty()
                .map { formatQuantity(it, allowFractions = unitCode == StockUnitCode.Count, grouping = false) }
                .filter { parseQuantityInput(it) !in fixedQuantities }
                .map { QuantityPreset(it + unitLabel, it) }
        }

    // 足すボタン（+50 など）の量。
    val addAmounts: List<Double> get() = quantityButtonsOf(unitLabel)?.add.orEmpty()

    internal fun withFixedPreset(preset: QuantityPreset) = copy(quantityText = preset.text, fixedText = preset.text, errorMessage = null)

    internal fun withUnit(option: String): InventoryPanel {
        val unit = memory.preferredUnit(option)

        return copy(unitLabel = unit, quantityText = initialQuantityInput(unit), fixedText = null, errorMessage = null)
    }

    // 読み直した食材にする。打っている単位が使えなくなったら、在庫の単位に戻す（数の意味が変わるので、打った数も消す）。
    internal fun withItem(item: InventoryItem): InventoryPanel {
        val next = copy(item = item, form = form.on(item))

        return if (next.isStockUnit || baseUnitLabel in next.unitOptions) next else next.withUnit(item.stockUnitLabel)
    }

    // 直していた分が、使い切ってなくなったら、フォームを閉じる。単位を変えるフォームは、量が変わったら、目安を入れ直す。
    private fun InventoryItemForm?.on(item: InventoryItem): InventoryItemForm? = when (this) {
        is InventoryItemForm.EditLot -> item.lots.find { it.id == lot.id }?.let { copy(lot = it) }
        is InventoryItemForm.ChangeUnit -> if (item == this.item) this else item.unitForm()
        else -> this
    }

    // フォームを開く・直す・閉じる（null）。増減する分が変わったら、打った量は消す。
    internal fun withForm(form: InventoryItemForm?): InventoryPanel {
        val next = copy(form = form, errorMessage = null)

        return if (next.editingLot?.id == editingLot?.id) next else next.withUnit(item.stockUnitLabel)
    }

    internal fun allocations(quantity: Double): List<LotAllocation>? = editingLot?.let { listOf(LotAllocation(it.id, quantity)) }

    // 覚える量。覚えないときは null。
    internal fun amountToRemember(): TypedAmount? {
        val typed = parseQuantityInput(quantityText)

        return if (isPresence || typed == null || (isStockUnit && quantityText == fixedText)) null else TypedAmount(item.name, unitLabel, typed)
    }

    // 打った量を、在庫の単位にする。
    internal fun stockQuantity(): StockQuantityInput {
        if (isPresence) return StockQuantityInput.Valid(1.0)

        val typed = parseQuantityInput(quantityText)
            ?: return StockQuantityInput.Invalid(quantityData.errorMessages.unreadable)
        val base = round6(typed * unitScale)

        if (base <= 0) return StockQuantityInput.Invalid(quantityData.errorMessages.notPositive)

        val quantity = if (isStockUnit) base else convertLotUnitAmount(lots, base, baseUnitLabel, item.stockUnit)

        return quantity?.takeIf { it > 0 }?.let(StockQuantityInput::Valid) ?: StockQuantityInput.Invalid(
            inventoryData.unconvertibleAmountMessage.replace("{from}", unitLabel).replace("{to}", item.stockUnitLabel),
        )
    }
}

// 打ったままの量（1.5kg なら 1.5 と kg）。
internal data class TypedAmount(val ingredientName: String, val unitLabel: String, val amount: Double)

internal sealed interface StockQuantityInput {
    data class Valid(val quantity: Double) : StockQuantityInput

    data class Invalid(val message: String) : StockQuantityInput
}
