package app.recipion.shared.inventory

import app.recipion.shared.config.STOCK_UNIT_CHANGE_CASES_JSON
import app.recipion.shared.config.quantityData
import app.recipion.shared.shopping.InventoryTrackingMode
import app.recipion.shared.shopping.StockUnitCode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

@Serializable
private data class StockUnitChangeCases(val options: List<Options>, val estimates: List<Estimate>) {
    @Serializable
    data class Unit(val stockUnitCode: StockUnitCode, val stockUnitLabel: String) {
        fun toDomain() = StockUnit(stockUnitCode, stockUnitLabel)
    }

    @Serializable
    data class Options(val ingredientName: String, val units: List<Unit>, val allowsCustom: Boolean)

    @Serializable
    data class Estimate(val name: String, val ingredientName: String, val quantity: Double, val from: Unit, val to: Unit, val expected: String)
}

class StockUnitChangeTest {
    // 選べる単位と、換算した目安が、Web と同じ。
    @Test
    fun matchesWeb() {
        val cases = Json.decodeFromString<StockUnitChangeCases>(STOCK_UNIT_CHANGE_CASES_JSON)

        for (it in cases.options) {
            assertEquals(it.units.map { unit -> unit.toDomain() }, listStockUnits(it.ingredientName), it.ingredientName)
            assertEquals(it.allowsCustom, allowsCustomStockUnit(it.ingredientName), it.ingredientName)
        }
        for (it in cases.estimates) {
            assertEquals(it.expected, estimateStockUnitQuantity(it.ingredientName, it.quantity, it.from.toDomain(), it.to.toDomain()), it.name)
        }
    }

    // 送る量は、入れた分だけ（空の分は、サーバーが換算する）。送れない入力は、送らずに理由を出す。
    @Test
    fun buildsChange() {
        data class Case(val name: String, val edit: (InventoryItemForm.ChangeUnit) -> InventoryItemForm.ChangeUnit, val expected: InventoryItemFormResult)

        fun change(unit: StockUnit, vararg quantities: Pair<String, Double>) = InventoryItemFormResult.Valid(
            ChangeStockUnit("i", unit.code, unit.label, quantities.map { (lotId, quantity) -> LotAllocation(lotId, quantity) }),
        )

        val gram = StockUnit(StockUnitCode.Gram, "g")
        val pack = StockUnit(StockUnitCode.Count, "パック")
        val lots = listOf("a", "b").map { InventoryLot(it, 2.0, null, null, null, false, "", "2026-12-01") }
        val item = InventoryItem("i", "謎の食材", null, null, lots, StockUnitCode.Count, "箱", InventoryTrackingMode.Exact, null)

        listOf(
            Case("片方だけ入れる", { it.choose(gram).withQuantity("b", "300") }, change(gram, "b" to 300.0)),
            Case("呼び名を決める", { it.choose(null).copy(customLabel = " パック ").withQuantity("a", "1/2") }, change(pack, "a" to 0.5)),
            Case("呼び名が空", { it.choose(null) }, InventoryItemFormResult.Invalid("単位の呼び名を入力してください")),
            Case("いまと同じ", { it.choose(null).copy(customLabel = "箱") }, InventoryItemFormResult.Invalid("いまの単位（箱）と同じです")),
            Case("読めない量", { it.choose(gram).withQuantity("a", "あ") }, InventoryItemFormResult.Invalid(quantityData.errorMessages.unreadable)),
        ).forEach { case -> assertEquals(case.expected, case.edit(item.unitForm()).toResult(), case.name) }
    }
}
