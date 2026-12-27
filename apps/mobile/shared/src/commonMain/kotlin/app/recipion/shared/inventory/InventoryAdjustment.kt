package app.recipion.shared.inventory

import app.recipion.shared.config.quantityData
import app.recipion.shared.quantity.QuantityPreset
import app.recipion.shared.quantity.findMeasureUnit
import app.recipion.shared.quantity.formatQuantityInput
import app.recipion.shared.quantity.initialQuantityInput
import app.recipion.shared.quantity.parseQuantityInput
import app.recipion.shared.quantity.quantityButtonsOf
import app.recipion.shared.quantity.round6
import app.recipion.shared.quantity.shareQuantityPresets
import app.recipion.shared.quantity.toggleMeasureUnit
import app.recipion.shared.shopping.InventoryTrackingMode
import app.recipion.shared.shopping.StockUnitCode
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class InventoryOperation {
    @SerialName("increase")
    Increase,

    @SerialName("decrease")
    Decrease,
}

// 在庫の画面での増減（POST /api/v1/inventory/adjustments）。量は、在庫の単位。
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class InventoryAdjustment(
    // 同じ ID で送り直しても、サーバーは1回だけ増減する。
    val transactionId: String,
    val inventoryItemId: String,
    val inputQuantity: Double,
    val inputUnitCode: StockUnitCode,
    val operation: InventoryOperation,
    @EncodeDefault val stockQuantityPerInputUnit: Double = 1.0,
    @EncodeDefault val reason: String = "manual-adjustment",
)

// 開いている食材のパネル。
data class InventoryPanel(
    val item: InventoryItem,
    val quantityText: String = initialQuantityInput(item.stockUnitLabel),
    // 打っている単位（在庫の単位か、g・ml に対する kg・L）。
    val unitLabel: String = item.stockUnitLabel,
    // 送っている操作。
    val running: InventoryOperation? = null,
    val errorMessage: String? = null,
) {
    val name: String get() = item.displayName ?: item.name

    val total: Double get() = item.totalQuantity

    val isPresence: Boolean get() = item.trackingMode == InventoryTrackingMode.Presence

    val stockLabel: String
        get() = stockQuantityLabel(total, item.trackingMode, item.stockUnitCode, item.stockUnitLabel)

    // 押すと切り替わる単位（g ⇄ kg・ml ⇄ L）。ほかの単位は null。
    val toggledUnitLabel: String? get() = toggleMeasureUnit(unitLabel)

    private val unitScale: Double
        get() = if (findMeasureUnit(unitLabel)?.isLarger == true) quantityData.largerMeasureFactor.toDouble() else 1.0

    // 「今ある分」と、その半分・1/3・1/4。
    val presets: List<QuantityPreset>
        get() = if (total > 0) {
            listOf(QuantityPreset("今ある分", formatQuantityInput(total / unitScale))) + shareQuantityPresets(total, unitLabel)
        } else {
            emptyList()
        }

    // 足すボタン（+50 など）の量。
    val addAmounts: List<Double> get() = quantityButtonsOf(unitLabel)?.add.orEmpty()

    // 打った量を、在庫の単位にする。
    internal fun stockQuantity(): StockQuantityInput {
        if (isPresence) return StockQuantityInput.Valid(1.0)

        val typed = parseQuantityInput(quantityText)
            ?: return StockQuantityInput.Invalid(quantityData.errorMessages.unreadable)
        val quantity = round6(typed * unitScale)

        return if (quantity > 0) StockQuantityInput.Valid(quantity) else StockQuantityInput.Invalid(quantityData.errorMessages.notPositive)
    }
}

internal sealed interface StockQuantityInput {
    data class Valid(val quantity: Double) : StockQuantityInput

    data class Invalid(val message: String) : StockQuantityInput
}
