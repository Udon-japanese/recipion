package app.recipion.shared.inventory

import app.recipion.shared.config.LOT_UNIT_CASES_JSON
import app.recipion.shared.shopping.StockUnitCode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

@Serializable
private data class LotUnitCases(val cases: List<Case>) {
    @Serializable
    data class Case(
        val name: String,
        val stock: Stock,
        val lots: List<Lot>,
        val units: List<String>,
        val conversions: List<Conversion>,
        val totals: List<Total>,
    )

    @Serializable
    data class Stock(val stockUnitCode: StockUnitCode, val stockUnitLabel: String)

    @Serializable
    data class Lot(val quantity: Double, val purchaseUnit: PurchaseUnit?)

    @Serializable
    data class Conversion(val quantity: Double, val unitLabel: String, val expected: Double?)

    @Serializable
    data class Total(val unitLabel: String, val expected: Double?)
}

class LotUnitsTest {
    // 打てる単位・在庫の単位への換算・合計の表し方が、Web と同じ。
    @Test
    fun lotUnitsMatchWeb() {
        for (case in Json.decodeFromString<LotUnitCases>(LOT_UNIT_CASES_JSON).cases) {
            val stock = StockUnit(case.stock.stockUnitCode, case.stock.stockUnitLabel)
            val lots = case.lots.map { InventoryLot("l", it.quantity, null, null, null, false, "", "", it.purchaseUnit) }

            assertEquals(case.units, listLotAmountUnits(lots, stock), case.name)
            for (it in case.conversions) {
                assertEquals(it.expected, convertLotUnitAmount(lots, it.quantity, it.unitLabel, stock), "${case.name}：$it")
            }
            for (it in case.totals) assertEquals(it.expected, lotsQuantityInUnit(lots, it.unitLabel, stock), "${case.name}：$it")
        }
    }
}
