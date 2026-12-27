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
    // 「つくった！」で引くとき："recipe" と、その操作の印。
    val sourceType: String? = null,
    val sourceId: String? = null,
    // どの分（ロット）を増減するか。なければ、サーバーが決める。
    val allocations: List<LotAllocation>? = null,
)

// 「つくった！」で引く分。reason と sourceId で、あとからまとめて戻せる。
internal fun recipeConsumption(
    transactionId: String,
    inventoryItemId: String,
    quantity: Double,
    unitCode: StockUnitCode,
    sourceId: String,
) = InventoryAdjustment(
    transactionId = transactionId,
    inventoryItemId = inventoryItemId,
    inputQuantity = quantity,
    inputUnitCode = unitCode,
    operation = InventoryOperation.Decrease,
    reason = "recipe-consumption",
    sourceType = "recipe",
    sourceId = sourceId,
)

// 「つくった！」で引いた量を直す（quantity は、直したあとの量。在庫の単位）。
@Serializable
data class ConsumptionCorrection(val transactionId: String, val sourceId: String, val inventoryItemId: String, val quantity: Double)

// 「つくった！」で引いた分を戻す。inventoryItemIds がなければ、まだ戻していない全部。
@Serializable
data class ConsumptionUndo(val sourceId: String, val inventoryItemIds: List<String>? = null)

// できあがりを、quantity 回分、在庫に入れる。
@Serializable
data class MadeRecipeStocking(val recipePublicId: String, val transactionId: String, val sourceId: String, val quantity: Double)

@Serializable
data class LotAllocation(val lotId: String, val quantity: Double)
