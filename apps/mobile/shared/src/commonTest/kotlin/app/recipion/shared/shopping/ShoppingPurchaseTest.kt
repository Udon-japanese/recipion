package app.recipion.shared.shopping

import app.recipion.shared.config.INVENTORY_PURCHASE_CASES_JSON
import app.recipion.shared.config.shoppingData
import app.recipion.shared.inventory.createInventoryPurchase
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.encodeToJsonElement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

@Serializable
private data class NeedsCase(val name: String, val unitLabel: String?, val expected: Boolean)

@Serializable
private data class InitialCase(val name: String, val unitLabel: String?, val text: String, val unit: String)

@Serializable
private data class UnitsCase(val name: String, val expected: List<String>)

@Serializable
private data class AmountCase(
    val name: String,
    val quantity: Double,
    val unitLabel: String?,
    val text: String,
    val unit: String,
    val isPresence: Boolean,
    val total: String?,
    val error: String?,
    val expected: InventoryConversion?,
)

@Serializable
private data class PayloadCase(
    val title: String,
    val name: String,
    val quantity: Double,
    val unitLabel: String?,
    val categoryId: String?,
    val now: String,
    val expected: JsonObject,
)

@Serializable
private data class PurchaseCases(
    val needsQuestion: List<NeedsCase>,
    val initialAmount: List<InitialCase>,
    val amountUnits: List<UnitsCase>,
    val amount: List<AmountCase>,
    val payload: List<PayloadCase>,
)

private const val T = "2026-12-27T00:00:00.000Z"

private fun itemOf(name: String, unitLabel: String?, quantity: Double = 1.0, categoryId: String? = null, id: String = "item") =
    ShoppingItem(id, name, quantity, unitLabel, null, categoryId, null, null, null, null, ShoppingItemStatus.Checked, 0.0, T, T)

// 数は、2 と 2.0 を同じとみなす。
private fun JsonElement.normalized(): Any? = when (this) {
    is JsonNull -> null
    is JsonObject -> mapValues { it.value.normalized() }
    is JsonPrimitive -> if (isString) content else doubleOrNull ?: content
    else -> this
}

// Web と共通のデータで、購入の確定の決まりが同じことを確かめる。
class ShoppingPurchaseTest {
    private val cases = Json.decodeFromString<PurchaseCases>(INVENTORY_PURCHASE_CASES_JSON)

    @Test
    fun questionsMatchWeb() {
        cases.needsQuestion.forEach { assertEquals(it.expected, itemOf(it.name, it.unitLabel).needsConversionQuestion(), "$it") }
        cases.initialAmount.forEach {
            assertEquals(PurchaseAmountDraft(it.text, it.unit), initialPurchaseAmount(itemOf(it.name, it.unitLabel)), "$it")
        }
        cases.amountUnits.forEach { assertEquals(it.expected, listPurchaseAmountUnits(it.name), "$it") }
    }

    @Test
    fun amountsMatchWeb() {
        val messages = shoppingData.purchaseAmount.errorMessages

        for (case in cases.amount) {
            val item = itemOf(case.name, case.unitLabel, case.quantity)
            val draft = PurchaseAmountDraft(case.text, case.unit, case.isPresence)
            val error = when (case.error) {
                null -> null
                "unitRequired" -> messages.unitRequired
                else -> messages.quantityRequired
            }

            assertEquals(error, draft.errorMessage(), "$case")
            assertEquals(case.total, draft.totalLabel(item), "$case")
            if (case.expected != null) assertEquals(item.copy(inventoryConversion = case.expected), draft.applyTo(item, T), "$case")
        }
    }

    @Test
    fun payloadsMatchWeb() {
        for (case in cases.payload) {
            val item = itemOf(case.name, case.unitLabel, case.quantity, case.categoryId, id = "00000000-0000-4000-8000-000000000001")
            val purchase = createInventoryPurchase(item, assertNotNull(item.resolvedConversion()), case.now) { "00000000-0000-4000-8000-000000000002" }

            assertEquals(case.expected.normalized(), Json.encodeToJsonElement(purchase).normalized(), case.title)
        }
    }
}
