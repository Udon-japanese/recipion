package app.recipion.shared.inventory

import app.recipion.shared.config.INVENTORY_REGISTRATION_CASES_JSON
import app.recipion.shared.ingredient.ingredientMemoryKey
import app.recipion.shared.quantity.findMeasureUnit
import app.recipion.shared.shopping.InventoryTrackingMode
import app.recipion.shared.shopping.StockUnitCode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

@Serializable
private data class RegistrationCases(val now: String, val cases: List<Case>) {
    @Serializable
    data class Case(
        val name: String,
        // [欄, 値] を、順に入れる（換算は、呼び名・量・単位の3つ）。
        val steps: List<List<String?>>,
        val preferredUnits: Map<String, String> = emptyMap(),
        val existing: Existing? = null,
        // 買い物メモの換算の記憶（新しい順）。
        val memories: List<PurchaseUnit> = emptyList(),
        // 前に入れた期限（古い順）。
        val enteredExpiries: List<EnteredExpiry> = emptyList(),
        val expected: Expected,
    )

    @Serializable
    data class Existing(
        val name: String,
        val stockUnitCode: StockUnitCode,
        val stockUnitLabel: String,
        val categoryId: String,
        // 新しい順。
        val purchaseUnits: List<PurchaseUnit> = emptyList(),
        val defaultStorage: InventoryStorage? = null,
        val defaultExpiryKind: ExpiryKind? = null,
    )

    @Serializable
    data class EnteredExpiry(val name: String, val acquiredOn: String, val expiresOn: String, val storage: InventoryStorage?)

    @Serializable
    data class Expected(
        val units: List<String>? = null,
        val allowsCustomUnit: Boolean? = null,
        val presets: Map<String, String>? = null,
        val conversion: String? = null,
        val conversionUnit: String? = null,
        val candidates: List<String>? = null,
        val input: Input? = null,
        val error: String? = null,
    )

    @Serializable
    data class Input(
        val ingredientName: String,
        val stockUnitCode: StockUnitCode,
        val stockUnitLabel: String,
        val trackingMode: InventoryTrackingMode,
        val categoryId: String?,
        val initialQuantity: Double,
        val markAsAvailable: Boolean,
        val lot: Lot? = null,
    )

    // 買った日は、アプリだけが送る（Web は、サーバーが今日にする）。
    @Serializable
    data class Lot(
        val expiresOn: String? = null,
        val expirySource: ExpirySource? = null,
        val expiryKind: ExpiryKind? = null,
        val storage: InventoryStorage? = null,
        val purchaseUnit: PurchaseUnit? = null,
    )
}

class InventoryRegistrationTest {
    // 選べる単位・よく使う数量・送る中身・断る理由が、Web と同じ。
    @Test
    fun registrationMatchesWeb() {
        val data = Json.decodeFromString<RegistrationCases>(INVENTORY_REGISTRATION_CASES_JSON)
        val today = japanDateOf(data.now)

        for (case in data.cases) {
            val items = listOfNotNull(case.existing).map {
                InventoryItem("i", it.name, null, it.categoryId, lotsOf(it.purchaseUnits), it.stockUnitCode, it.stockUnitLabel, InventoryTrackingMode.Estimated, it.defaultStorage, defaultExpiryKind = it.defaultExpiryKind)
            }
            val draft = case.steps.fold(InventoryRegistrationDraft()) { draft, step ->
                val (field, value) = step
                val text = value.orEmpty()

                when (field) {
                    "name" -> draft.rename(text, items).withMemory(memoryOf(case.preferredUnits[text]).copy(purchaseUnits = case.memories, learnedDays = learnedDaysOf(case, text)))
                    "quantity" -> draft.copy(quantityText = text)
                    "unit" -> draft.withUnit(draft.unitOptions.first { it.inputLabel == text })
                    "customUnit" -> draft.withCustomUnit(text)
                    "trackingMode" -> draft.withTrackingMode(Json.decodeFromString("\"$text\""))
                    "category" -> draft.withCategory(value)
                    "expiresOn" -> draft.changeExpiry(today) { it.withDate(value?.ifEmpty { null }) }
                    "storage" -> draft.changeExpiry(today) { it.toggleStorage(Json.decodeFromString("\"$text\"")) }
                    "conversion" -> draft.withPurchaseUnit(PurchaseUnitDraft(text, step[2].orEmpty(), step[3].orEmpty()))
                    else -> error("知らない操作です：$field")
                }
            }
            val expected = case.expected

            expected.units?.let { units -> assertEquals(units, draft.unitOptions.map { it.inputLabel }, case.name) }
            expected.allowsCustomUnit?.let { assertEquals(it, draft.allowsCustomUnit, case.name) }
            expected.presets?.let { presets -> assertEquals(presets, draft.presets.associate { it.label to it.text }, case.name) }
            expected.conversion?.let { assertEquals(it, draft.purchaseUnit.summary(draft.unit.stock), case.name) }
            expected.conversionUnit?.let { assertEquals(it, draft.purchaseUnit.quantityUnitLabel, case.name) }
            expected.candidates?.let { labels -> assertEquals(labels, draft.purchaseUnitCandidates.map { it.chipLabel() }, case.name) }
            assertEquals(expected.error, draft.errorMessage(), case.name)
            expected.input?.let { input ->
                val sent = draft.toRegistration("t", today).toInput()

                assertEquals(input, if (input.lot == null) sent.copy(lot = null) else sent, case.name)
            }
        }
    }

    // カレンダーの値（UTC の0時）と日付を、ずらさずに行き来する。
    @Test
    fun calendarDateRoundTrip() {
        assertEquals(1_798_416_000_000, dateToUtcMillis("2026-12-28"))
        assertEquals("2026-12-28", dateOfUtcMillis(dateToUtcMillis("2026-12-28")))
    }

    private fun lotsOf(units: List<PurchaseUnit>) =
        units.mapIndexed { index, unit -> InventoryLot("l$index", 1.0, null, null, null, false, "2026-12-0${9 - index}", "2026-12-01", unit) }.reversed()

    private fun learnedDaysOf(case: RegistrationCases.Case, name: String) = learnedDaysOf(
        case.enteredExpiries
            .filter { ingredientMemoryKey(it.name) == ingredientMemoryKey(name) }
            .mapNotNull { InventoryLotInput(it.acquiredOn, it.expiresOn, null, ExpirySource.Entered, it.storage).daysToLearn() },
    )

    private fun memoryOf(unit: String?) =
        AmountMemory(largerUnits = findMeasureUnit(unit)?.let { mapOf(it.kind to it.isLarger) }.orEmpty())

    private fun InventoryRegistration.toInput() = RegistrationCases.Input(
        ingredientName,
        stockUnitCode,
        stockUnitLabel,
        trackingMode,
        categoryId,
        initialQuantity,
        markAsAvailable,
        assertNotNull(lot).run { RegistrationCases.Lot(expiresOn, expirySource, expiryKind, storage, purchaseUnit) },
    )
}
