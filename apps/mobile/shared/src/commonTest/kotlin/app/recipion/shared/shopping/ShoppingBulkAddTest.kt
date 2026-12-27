package app.recipion.shared.shopping

import app.recipion.shared.config.SHOPPING_BULK_ADD_CASES_JSON
import app.recipion.shared.ingredient.normalizeIngredientName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@Serializable
private data class StoreCase(val id: String, val name: String)

@Serializable
private data class ParsedLine(
    val name: String,
    val quantity: Double,
    val unitLabel: String?,
    val storeId: String?,
    val unknownStoreName: String?,
)

@Serializable
private data class ParseCase(val title: String, val text: String, val expected: List<ParsedLine>)

@Serializable
private data class Memory(val name: String, val unitLabel: String, val perUnit: Double, val usedAt: Double)

@Serializable
private data class UsualAmount(val name: String, val quantity: Double, val unitLabel: String)

@Serializable
private data class FilledLine(val name: String, val quantity: Double, val unitLabel: String?, val perUnit: Double?)

@Serializable
private data class DefaultsCase(
    val title: String,
    val text: String,
    val conversionMemories: List<Memory>,
    val itemMemory: UsualAmount?,
    val expected: List<FilledLine>,
)

@Serializable
private data class CompleteCase(
    val title: String,
    val before: String,
    val after: String,
    val isComposing: Boolean,
    val contains: List<String>,
    val excludes: List<String>,
    val exact: List<String>?,
)

@Serializable
private data class ApplyCase(val text: String, val label: String, val expected: String)

@Serializable
private data class BulkAddCases(
    val stores: List<StoreCase>,
    val parse: List<ParseCase>,
    val defaults: List<DefaultsCase>,
    val complete: List<CompleteCase>,
    val applyCompletion: List<ApplyCase>,
)

private const val NOW = "2026-12-27T00:00:00.000Z"

private fun key(name: String) = assertNotNull(normalizeIngredientName(name))

class ShoppingBulkAddTest {
    private val cases = Json.decodeFromString<BulkAddCases>(SHOPPING_BULK_ADD_CASES_JSON)
    private val stores = cases.stores.mapIndexed { index, store -> ShoppingStore(store.id, store.name, index, NOW) }

    @Test
    fun linesMatchWeb() {
        for (case in cases.parse) {
            val lines = parseShoppingMemo(case.text, stores)
                .map { ParsedLine(it.name, it.quantity, it.unitLabel, it.storeId, it.unknownStoreName) }

            assertEquals(case.expected, lines, case.title)
        }
    }

    @Test
    fun missingUnitsAreFilledLikeWeb() {
        for (case in cases.defaults) {
            val memo = ShoppingMemoData(
                conversionMemories = case.conversionMemories.map {
                    val conversion =
                        InventoryConversion(it.unitLabel, StockUnitCode.Milliliter, "ml", it.perUnit, InventoryTrackingMode.Estimated)

                    ShoppingConversionMemory("${it.name}-${it.unitLabel}", key(it.name), it.unitLabel, conversion, usedAt = it.usedAt)
                },
                itemMemories = listOfNotNull(case.itemMemory).map {
                    ShoppingItemMemory(key(it.name), it.quantity, it.unitLabel, null, null, usedAt = 1.0)
                },
            )
            val lines = readShoppingMemo(case.text, memo)
                .map { FilledLine(it.name, it.quantity, it.unitLabel, it.inventoryConversion?.stockQuantityPerInputUnit) }

            assertEquals(case.expected, lines, case.title)
        }
    }

    @Test
    fun suggestionsMatchWeb() {
        for (case in cases.complete) {
            val labels = completeShoppingMemo(case.before + case.after, case.before.length, stores, case.isComposing)
                ?.suggestions.orEmpty().map { it.label }

            assertEquals(emptyList(), case.contains - labels.toSet(), case.title)
            assertEquals(emptyList(), case.excludes.filter { it in labels }, case.title)
            case.exact?.let { assertEquals(it, labels, case.title) }
        }
        for (case in cases.applyCompletion) {
            val completion = assertNotNull(completeShoppingMemo(case.text, case.text.length, stores, isComposing = false))
            val suggestion = completion.suggestions.single { it.label == case.label }

            assertEquals(case.expected to case.expected.length, completion.apply(case.text, suggestion))
        }
    }

    // 書いた順に最後へ足す。店を書いていない行で、「いつも買う店」を忘れない。
    @Test
    fun linesAreAddedInOrder() {
        val salt = createShoppingItem(ShoppingItemDraft("塩"), ShoppingMemoData(), NOW) { "old" }.copy(sortOrder = 4.0)
        val memo = ShoppingMemoData(
            items = listOf(salt),
            stores = stores,
            storeDefaults = listOf(ShoppingStoreDefault(key("牛乳"), "seven")),
        )
        var count = 0
        val change = bulkAddChange(
            readShoppingMemo("牛乳 2本\nレタス 1/3\n卵 @イオン", memo),
            memo,
            branch = null,
            now = NOW,
            createId = { "id-${count++}" },
        )
        val items = change.put.filterIsInstance<ShoppingItem>()

        assertEquals(listOf("牛乳", "レタス", "卵"), items.map { it.name })
        assertEquals(listOf(5.0, 6.0, 7.0), items.map { it.sortOrder })
        assertEquals(1.0 / 3, items[1].quantity)
        assertEquals("eggs", items[2].categoryId)
        assertEquals(listOf(ShoppingStoreDefault(key("卵"), "aeon")), change.put.filterIsInstance<ShoppingStoreDefault>())
        assertEquals(emptyList(), change.delete)
    }

    // 保存できない行があれば、足す前に理由を出す。
    @Test
    fun unsavableLinesAreReported() {
        assertNull(bulkAddError(readShoppingMemo("卵 10個\n牛乳", ShoppingMemoData())))
        for (text in listOf("卵\n" + "あ".repeat(101), "卵 1/0個")) {
            assertNotNull(bulkAddError(readShoppingMemo(text, ShoppingMemoData())), text)
        }
    }
}
