package app.recipion.shared.quantity

import app.recipion.shared.config.QUANTITY_CASES_JSON
import app.recipion.shared.shopping.StockUnitCode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

@Serializable
private data class ParseCase(val input: String, val expected: Double?)

@Serializable
private data class FormatCase(val value: Double, val expected: String)

@Serializable
private data class AmountCase(val quantity: Double, val unit: String?, val expected: String)

@Serializable
private data class StockAmountCase(val quantity: Double, val stockUnitCode: StockUnitCode, val unit: String, val expected: String)

@Serializable
private data class ToggleCase(val unit: String, val expected: String?)

@Serializable
private data class ButtonsCase(val unit: String?, val expected: List<String>)

@Serializable
private data class AddCase(val current: String, val amount: Double, val expected: String)

@Serializable
private data class InitialCase(val unit: String?, val expected: String)

@Serializable
private data class ShareCase(val available: Double, val unit: String?, val expected: List<String>)

@Serializable
private data class QuantityCases(
    val parse: List<ParseCase>,
    val format: List<FormatCase>,
    val formatForInput: List<FormatCase>,
    val formatAmount: List<AmountCase>,
    val formatStockAmount: List<StockAmountCase>,
    val toggleUnit: List<ToggleCase>,
    val buttons: List<ButtonsCase>,
    val addToInput: List<AddCase>,
    val initialInput: List<InitialCase>,
    val shares: List<ShareCase>,
)

// Web と同じデータで、数量の読み取りと表示が同じ結果になることを確かめる。
class QuantityTest {
    private val cases = Json.decodeFromString<QuantityCases>(QUANTITY_CASES_JSON)

    @Test
    fun parseMatchesWeb() {
        for (case in cases.parse) assertEquals(case.expected, parseQuantityInput(case.input), "「${case.input}」")
    }

    @Test
    fun formatMatchesWeb() {
        for (case in cases.format) assertEquals(case.expected, formatQuantity(case.value), "${case.value}")
        for (case in cases.formatForInput) assertEquals(case.expected, formatQuantity(case.value, grouping = false), "${case.value}")
        for (case in cases.formatAmount) assertEquals(case.expected, formatAmountForUnit(case.quantity, case.unit), "$case")
        for (case in cases.formatStockAmount) {
            assertEquals(case.expected, formatStockAmount(case.quantity, case.stockUnitCode, case.unit), "$case")
        }
    }

    @Test
    fun buttonsMatchWeb() {
        for (case in cases.buttons) {
            val buttons = quantityButtonsOf(case.unit)

            assertEquals(case.expected, buttons?.set.orEmpty() + buttons?.add.orEmpty().map { "+${formatQuantityInput(it)}" }, "$case")
        }
        for (case in cases.addToInput) assertEquals(case.expected, addToQuantityInput(case.current, case.amount), "$case")
        for (case in cases.initialInput) assertEquals(case.expected, initialQuantityInput(case.unit), "$case")
        for (case in cases.shares) {
            assertEquals(case.expected, shareQuantityPresets(case.available, case.unit).map { "${it.label}=${it.text}" }, "$case")
        }
    }

    @Test
    fun toggleUnitMatchesWeb() {
        for (case in cases.toggleUnit) assertEquals(case.expected, toggleMeasureUnit(case.unit), "「${case.unit}」")
    }
}
