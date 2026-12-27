package app.recipion.shared.inventory

import app.recipion.shared.config.shoppingData
import app.recipion.shared.ingredient.convertToStockQuantity
import app.recipion.shared.ingredient.findIngredientCatalogEntry
import app.recipion.shared.ingredient.isSameIngredient
import app.recipion.shared.shopping.InventoryConversion
import app.recipion.shared.shopping.InventoryTrackingMode
import app.recipion.shared.shopping.ShoppingItem
import app.recipion.shared.shopping.StockUnitCode

// 買ったものを、残っている在庫に足せるか。Web の stock-unit-mismatch.ts・purchase-stock-quantity.ts と同じ決まり。

// 在庫に量が残っている（量を数える）食材の、在庫の単位。空の在庫は、サーバーが買った単位に変えるので、なし。
internal fun List<InventoryItem>.stockedUnitOf(ingredientName: String): StockUnit? =
    find { !it.isDish && isSameIngredient(it.name, ingredientName) }
        ?.takeIf { it.trackingMode != InventoryTrackingMode.Presence && it.totalQuantity > 0 }
        ?.stockUnit

// 買った量を、在庫の単位に直せるか（直せないと、サーバーに断られる）。
internal fun ShoppingItem.fitsStockUnit(conversion: InventoryConversion, stock: StockUnit): Boolean {
    val isCount = conversion.stockUnitCode == StockUnitCode.Count

    if (conversion.stockUnitCode == stock.code && (!isCount || conversion.stockUnitLabel == stock.label)) return true

    // 在庫の単位で買ったら、数のまま足す（1つあたりは、ロットの換算に残る）。
    if (stock.code == StockUnitCode.Count &&
        (conversion.inputUnitCode == stock.label || (!isCount && conversion.inputUnitCode == "count"))
    ) {
        return true
    }

    return convertToStockQuantity(
        quantity = quantity * conversion.stockQuantityPerInputUnit,
        unitLabel = conversion.stockUnitLabel,
        stockUnitCode = stock.code,
        stockUnitLabel = stock.label,
        entry = findIngredientCatalogEntry(name),
    ) != null
}

fun StockUnit.hint(): String = shoppingData.purchaseAmount.stockUnitHint.replace("{unit}", label)
