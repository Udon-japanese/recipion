package app.recipion.shared.inventory

import app.recipion.shared.config.quantityData
import app.recipion.shared.ingredient.convertToStockQuantity
import app.recipion.shared.quantity.round6
import app.recipion.shared.shopping.StockUnitCode

// ロットの換算（1個＝110g など）の単位で、量を打つ・表す。Web の lot-unit-decrease.ts と同じ決まり。

private const val EPSILON = 1e-9

data class StockUnit(val code: StockUnitCode, val label: String)

// 重さ・体積で数える在庫か。
val StockUnit.isMeasured: Boolean get() = code != StockUnitCode.Count

val InventoryItem.stockUnit: StockUnit get() = StockUnit(stockUnitCode, stockUnitLabel)

// 換算の左（1個＝110g の「個」）が、在庫の単位か。
private fun PurchaseUnit.isPer(stock: StockUnit): Boolean =
    label == stock.label || (stock.code == StockUnitCode.Count && label == quantityData.genericCountUnit)

// 在庫の単位のほかに、量を打てる単位（在庫が個で 1個＝110g なら g、在庫が g で 1玉＝200g なら 玉）。
internal fun listLotAmountUnits(lots: List<InventoryLot>, stock: StockUnit): List<String> =
    lots.filter { it.quantity > 0 }
        .mapNotNull { lot ->
            lot.purchaseUnit?.let { unit ->
                when {
                    unit.isPer(stock) -> unit.quantityUnitLabel
                    unit.quantityUnitLabel == stock.label -> unit.label
                    else -> null
                }
            }
        }
        .distinct()
        .filter { it != stock.label }

// 打った量の全部が、このロットの換算で、在庫のいくつに当たるか。換算が使えなければ null。
private fun PurchaseUnit.stockQuantityOf(amount: Double, unitLabel: String, stock: StockUnit): Double? {
    if (isPer(stock)) {
        val inQuantityUnit = when (quantityUnitLabel) {
            "g" -> convertToStockQuantity(amount, unitLabel, StockUnitCode.Gram)
            "ml" -> convertToStockQuantity(amount, unitLabel, StockUnitCode.Milliliter)
            else -> amount.takeIf { unitLabel == quantityUnitLabel }
        }

        return inQuantityUnit?.let { round6(it / quantity) }
    }

    return if (quantityUnitLabel == stock.label && unitLabel == label) round6(amount * quantity) else null
}

/**
 * 打った量（換算の単位）を、在庫の単位にする。ロットを使う順に、それぞれの換算で量る。
 * 在庫を超える量も、そのまま返す（足りないときの扱いは、サーバーの引き算に任せる）。
 * 量れないロットに当たったら null（引く順が、サーバーの引き算と合わなくなるため）。
 */
internal fun convertLotUnitAmount(lots: List<InventoryLot>, amount: Double, unitLabel: String, stock: StockUnit): Double? {
    // まだ引いていない割合（1 が全部）。
    var rest = 1.0
    var taken = 0.0
    var lastPerAmount: Double? = null

    for (lot in lots.filter { it.quantity > 0 }) {
        val perAmount = lot.purchaseUnit?.stockQuantityOf(amount, unitLabel, stock)?.takeIf { it > 0 } ?: return null
        val take = round6(perAmount * rest)

        lastPerAmount = perAmount

        if (take <= lot.quantity + EPSILON) return round6(taken + take)

        rest -= lot.quantity / perAmount
        taken = round6(taken + lot.quantity)

        if (rest <= EPSILON) return taken
    }

    return lastPerAmount?.let { round6(taken + rest * it) }
}

// 在庫の合計を、換算の単位で表す（1個＝110g の3個 → 330g）。1つでも直せないロットがあれば null。
internal fun lotsQuantityInUnit(lots: List<InventoryLot>, unitLabel: String, stock: StockUnit): Double? {
    val quantities = lots.filter { it.quantity > 0 }.map { lot ->
        val unit = lot.purchaseUnit

        when {
            unit == null -> return null
            unit.isPer(stock) && unit.quantityUnitLabel == unitLabel -> round6(lot.quantity * unit.quantity)
            unit.quantityUnitLabel == stock.label && unit.label == unitLabel -> round6(lot.quantity / unit.quantity)
            else -> return null
        }
    }

    return if (quantities.isEmpty()) null else round6(quantities.sum())
}
