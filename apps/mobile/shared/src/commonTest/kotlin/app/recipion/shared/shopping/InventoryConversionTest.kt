package app.recipion.shared.shopping

import app.recipion.shared.config.INVENTORY_CONVERSION_CASES_JSON
import app.recipion.shared.ingredient.convertToStockQuantity
import app.recipion.shared.ingredient.findIngredientCatalogEntry
import app.recipion.shared.ingredient.normalizeIngredientName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@Serializable
private data class ConvertCase(
    val name: String?,
    val quantity: Double,
    val unitLabel: String?,
    val stockUnitCode: StockUnitCode,
    val stockUnitLabel: String?,
    val expected: Double?,
)

@Serializable
private data class Inferred(
    val inputUnitCode: String,
    val stockUnitCode: StockUnitCode,
    val stockQuantityPerInputUnit: Double,
    val trackingMode: InventoryTrackingMode,
)

@Serializable
private data class InferCase(val name: String, val unitLabel: String?, val expected: Inferred?)

@Serializable
private data class BoughtAmount(val name: String, val quantity: Double, val unitLabel: String?)

@Serializable
private data class RememberedConversion(
    val name: String,
    val unitLabel: String,
    val gramsPerUnit: Double,
    val usedAt: Double,
    val quantity: Double? = null,
)

@Serializable
private data class ChoicesCase(
    val title: String,
    val itemName: String,
    val itemMemories: List<BoughtAmount>,
    val conversionMemories: List<RememberedConversion>,
    val expected: List<String>,
)

@Serializable
private data class ConversionCases(
    val convertToStock: List<ConvertCase>,
    val infer: List<InferCase>,
    val rememberedChoices: List<ChoicesCase>,
)

private const val NOW = "2026-12-27T00:00:00.000Z"

private fun key(name: String) = assertNotNull(normalizeIngredientName(name))

private fun grams(unit: String, perUnit: Double) =
    InventoryConversion(unit, StockUnitCode.Gram, "g", perUnit, InventoryTrackingMode.Estimated)

private fun memory(key: String, name: String, unit: String, perUnit: Double, usedAt: Double, quantity: Double? = null) =
    ShoppingConversionMemory(key, key(name), unit, grams(unit, perUnit), quantity, usedAt)

private fun create(draft: ShoppingItemDraft) = createShoppingItem(draft, ShoppingMemoData(), NOW) { "id" }

class InventoryConversionTest {
    private val cases = Json.decodeFromString<ConversionCases>(INVENTORY_CONVERSION_CASES_JSON)

    @Test
    fun conversionsMatchWeb() {
        for (case in cases.convertToStock) {
            val entry = case.name?.let { assertNotNull(findIngredientCatalogEntry(it), it) }

            assertEquals(
                case.expected,
                convertToStockQuantity(case.quantity, case.unitLabel, case.stockUnitCode, case.stockUnitLabel, entry),
                "$case",
            )
        }
        for (case in cases.infer) {
            val actual = inferInventoryConversion(case.name, case.unitLabel)

            assertEquals(
                case.expected,
                actual?.let { Inferred(it.inputUnitCode, it.stockUnitCode, it.stockQuantityPerInputUnit, it.trackingMode) },
                "$case",
            )
        }
    }

    @Test
    fun rememberedChoicesMatchWeb() {
        for (case in cases.rememberedChoices) {
            val memo = ShoppingMemoData(
                itemMemories = case.itemMemories.map { ShoppingItemMemory(key(it.name), it.quantity, it.unitLabel, null, null, 10.0) },
                conversionMemories = case.conversionMemories.mapIndexed { index, it ->
                    memory("$index", it.name, it.unitLabel, it.gramsPerUnit, it.usedAt, it.quantity)
                },
            )

            assertEquals(case.expected, listRememberedChoices(case.itemName, memo).map { it.label }, case.title)
        }
    }

    // 覚えた買い方と同じ中身の「よく使う数量」は、重ねて出さない。
    @Test
    fun presetsSkipRememberedAmounts() {
        val presets = listAmountChoices("牛乳", ShoppingMemoData())
        val first = presets.first()
        val memo = ShoppingMemoData(
            itemMemories = listOf(ShoppingItemMemory(key("牛乳"), first.quantity, first.unitLabel, null, null, 1.0)),
        )

        assertEquals(presets.size, listAmountChoices("牛乳", memo).size)
    }

    // 換算は「チップで決めたもの → 名前と単位が同じなら今のもの → 推定」。名前や単位を変えたら、前の換算を残さない。
    @Test
    fun itemConversionFollowsNameAndUnit() {
        val choice = ShoppingAmountChoice("", 2.0, "パック", grams("パック", 300.0))
        val draft = ShoppingItemDraft("鶏もも肉").withChoice(choice)
        val chicken = create(draft)

        assertEquals(choice.inventoryConversion, chicken.inventoryConversion)
        assertEquals(choice.inventoryConversion, draftOf(chicken).withQuantity("1/2").applyTo(chicken, NOW).inventoryConversion)
        assertEquals(choice.inventoryConversion, draftOf(chicken).rename("鶏").rename("鶏もも肉").applyTo(chicken, NOW).inventoryConversion)
        assertEquals(grams("g", 1.0), draftOf(chicken).withUnit("g").applyTo(chicken, NOW).inventoryConversion)
        assertNull(create(draft.rename("謎の食材")).inventoryConversion)
    }

    // 同じ中身は1件のまま新しくし、違う中身は足して、上限（2件）を超えた古いものを消す。ほかの食材は変えない。
    @Test
    fun rememberingConversionKeepsLimit() {
        val old = memory("a", "鶏もも肉", "パック", 300.0, 1.0, 3.0)
        val newer = memory("b", "鶏もも肉", "袋", 500.0, 2.0)
        val memo = ShoppingMemoData(conversionMemories = listOf(old, newer, memory("c", "牛乳", "本", 1000.0, 0.0)))

        fun remember(perUnit: Double) = rememberConversionChange(
            memo,
            create(ShoppingItemDraft("鶏もも肉").withChoice(ShoppingAmountChoice("", 1.0, "パック", grams("パック", perUnit)))),
            usedAt = 9.0,
        ) { "new" }

        assertEquals(ShoppingMemoChange(put = listOf(old.copy(quantity = 1.0, usedAt = 9.0))), remember(300.0))
        assertEquals(
            ShoppingMemoChange(put = listOf(memory("new", "鶏もも肉", "パック", 250.0, 9.0, 1.0)), delete = listOf(old)),
            remember(250.0),
        )
    }
}
