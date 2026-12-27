package app.recipion.shared.shopping

import app.recipion.shared.config.INGREDIENT_SEARCH_CASES_JSON
import app.recipion.shared.config.SHOPPING_ITEM_INPUT_CASES_JSON
import app.recipion.shared.ingredient.normalizeIngredientName
import app.recipion.shared.ingredient.searchIngredientCatalog
import app.recipion.shared.ingredient.suggestIngredientNames
import app.recipion.shared.itemcategory.inferItemCategory
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@Serializable
private data class NameCase(val name: String, val expected: String?)

@Serializable
private data class SortItem(val name: String, val categoryId: String?, val sortOrder: Double)

@Serializable
private data class SortCase(val title: String, val direction: String, val items: List<SortItem>, val expected: List<String>)

@Serializable
private data class UsedUnit(val name: String, val unitLabel: String, val usedAt: Double)

@Serializable
private data class UnitChipsCase(
    val title: String,
    val itemName: String,
    val itemMemories: List<UsedUnit>,
    val conversionMemories: List<UsedUnit>,
    val expected: List<String>,
)

@Serializable
private data class InputCases(
    val normalizeName: List<NameCase>,
    val inferCategory: List<NameCase>,
    val sortByCategory: List<SortCase>,
    val unitChips: List<UnitChipsCase>,
)

@Serializable
private data class SearchCase(val query: String, val first: String?, val contains: List<String>)

@Serializable
private data class SearchCases(val search: List<SearchCase>)

private const val T1 = "2026-12-27T00:00:00.000Z"
private const val T2 = "2026-12-27T01:00:00.000Z"

private fun key(name: String) = assertNotNull(normalizeIngredientName(name))

private fun conversion(unit: String, perUnit: Double = 1.0) =
    InventoryConversion(unit, StockUnitCode.Count, "個", perUnit, InventoryTrackingMode.Estimated)

private fun conversionMemory(name: String, unit: String, usedAt: Double, perUnit: Double = 1.0) =
    ShoppingConversionMemory("$name-$unit-$usedAt", key(name), unit, conversion(unit, perUnit), usedAt = usedAt)

private fun itemMemory(name: String, unit: String?, usedAt: Double = 1.0, quantity: Double = 1.0, categoryId: String? = null) =
    ShoppingItemMemory(key(name), quantity, unit, categoryId, categoryId?.let { CategoryAssignment.Manual }, usedAt)

private fun create(draft: ShoppingItemDraft, memo: ShoppingMemoData = ShoppingMemoData()) =
    createShoppingItem(draft, memo, now = T1, createId = { "id-${draft.name}" })

class ShoppingItemInputTest {
    private val cases = Json.decodeFromString<InputCases>(SHOPPING_ITEM_INPUT_CASES_JSON)

    @Test
    fun namesAndCategoriesMatchWeb() {
        for (case in cases.normalizeName) assertEquals(case.expected, normalizeIngredientName(case.name), "「${case.name}」")
        for (case in cases.inferCategory) assertEquals(case.expected, inferItemCategory(case.name), "「${case.name}」")
    }

    @Test
    fun ingredientSearchMatchesWeb() {
        for (case in Json.decodeFromString<SearchCases>(INGREDIENT_SEARCH_CASES_JSON).search) {
            val names = searchIngredientCatalog(case.query, limit = 50).map { it.name }

            assertEquals(case.first, names.firstOrNull(), "$case")
            assertEquals(emptyList(), case.contains - names.toSet(), "$case")
        }
    }

    // 決まった名前には出さない。変換中は、読みが別名と同じでも出す。
    @Test
    fun suggestionsStopAtKnownNames() {
        assertEquals(emptyList(), suggestIngredientNames("たまご", isComposing = false))
        assertEquals("卵", suggestIngredientNames("たまご", isComposing = true).first())
        assertEquals(emptyList(), suggestIngredientNames("", isComposing = true))
    }

    @Test
    fun sortMatchesWeb() {
        for (case in cases.sortByCategory) {
            val items = case.items.map { create(ShoppingItemDraft(it.name)).copy(categoryId = it.categoryId, sortOrder = it.sortOrder) }
            val changed = sortItemsByCategory(items, reversed = case.direction == "reverse", now = T2).associateBy { it.id }
            val sorted = items.map { changed[it.id] ?: it }.sortedBy { it.sortOrder }

            assertEquals(case.expected, sorted.map { it.name }, case.title)
            assertEquals(case.expected.indices.map { it.toDouble() }, sorted.map { it.sortOrder }, case.title)
        }
    }

    @Test
    fun unitChipsMatchWeb() {
        for (case in cases.unitChips) {
            val memo = ShoppingMemoData(
                itemMemories = case.itemMemories.map { itemMemory(it.name, it.unitLabel, it.usedAt) },
                conversionMemories = case.conversionMemories.map { conversionMemory(it.name, it.unitLabel, it.usedAt) },
            )

            assertEquals(case.expected, listShoppingUnitChips(case.itemName, memo), case.title)
        }
    }

    @Test
    fun chosenMeasureChipTogglesUnit() {
        assertEquals("kg", unitAfterChip("g", "g"))
        assertEquals("g", unitAfterChip("kg", "g"))
        assertEquals("袋", unitAfterChip("g", "袋"))
        assertEquals("袋", unitAfterChip("袋", "袋"))
    }

    // 自分で決めていない欄だけを、前の買い方で埋める。名前を打ち直したら、埋めた値は残さない。
    @Test
    fun renameFillsOnlyUnchosenFields() {
        val milk = ShoppingMemoData(itemMemories = listOf(itemMemory("牛乳", "本", quantity = 2.0, categoryId = "other")))
        val filled = ShoppingItemDraft().rename("牛乳", milk)

        assertEquals(ShoppingItemDraft("牛乳", "2", "本", categoryId = "other"), filled)
        assertEquals(ShoppingItemDraft("卵", "1", "", categoryId = "eggs"), filled.rename("卵", milk))

        val chosen = ShoppingItemDraft().withQuantity("3").withCategory("deli").rename("牛乳", milk)

        assertEquals("3", chosen.quantityText)
        assertEquals("", chosen.unitLabel)
        assertEquals("deli", chosen.categoryId)
    }

    @Test
    fun invalidDraftsAreRejected() {
        val valid = ShoppingItemDraft(name = "卵")

        assertNull(valid.errorMessage())
        for (draft in listOf(
            valid.copy(name = " "),
            valid.copy(name = "あ".repeat(101)),
            valid.copy(unitLabel = "あ".repeat(101)),
            valid.copy(quantityText = "abc"),
            valid.copy(quantityText = "0"),
            valid.copy(quantityText = "9".repeat(400)),
        )) {
            assertNotNull(draft.errorMessage(), "$draft")
        }
    }

    // 決めていないものだけを埋め、変えた項目だけを返す（変えていない行に、送る印を付けない）。
    @Test
    fun categorizesOnlyUnassignedItems() {
        val egg = create(ShoppingItemDraft("卵"))
        val chosenNone = egg.copy(id = "none", categoryAssignment = CategoryAssignment.Manual)
        val unknown = create(ShoppingItemDraft("謎の商品"))

        assertEquals(
            listOf(egg.copy(categoryId = "eggs", categoryAssignment = CategoryAssignment.Automatic, updatedAt = T2)),
            categorizeUnassignedItems(listOf(egg, chosenNone, unknown), now = T2),
        )
    }
}
