package app.recipion.shared.inventory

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
    // どの分（ロット）を増減するか。なければ、サーバーが決める。
    val allocations: List<LotAllocation>? = null,
)

@Serializable
data class LotAllocation(val lotId: String, val quantity: Double)
