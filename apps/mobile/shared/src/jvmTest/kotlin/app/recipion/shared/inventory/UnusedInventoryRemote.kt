package app.recipion.shared.inventory

import app.recipion.shared.shopping.OwnerScope

// 呼ばれたら失敗する。テストで使う操作だけを上書きする。
open class UnusedInventoryRemote : InventoryRemote {
    override suspend fun fetch(ownerScope: OwnerScope.User): String = error("使わない")

    override suspend fun adjust(adjustment: InventoryAdjustment): String = error("使わない")

    override suspend fun change(change: InventoryItemChange): String = error("使わない")

    override suspend fun delete(inventoryItemId: String): Unit = error("使わない")

    override suspend fun register(ownerScope: OwnerScope.User, registration: InventoryRegistration): Unit = error("使わない")

    override suspend fun correctConsumption(correction: ConsumptionCorrection): String = error("使わない")

    override suspend fun undoConsumption(undo: ConsumptionUndo): String = error("使わない")

    override suspend fun stockMadeRecipe(stocking: MadeRecipeStocking): Unit = error("使わない")
}
