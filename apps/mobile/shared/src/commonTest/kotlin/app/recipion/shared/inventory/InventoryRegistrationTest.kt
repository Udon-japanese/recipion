package app.recipion.shared.inventory

import app.recipion.shared.config.INVENTORY_REGISTRATION_CASES_JSON
import app.recipion.shared.quantity.findMeasureUnit
import app.recipion.shared.shopping.InventoryTrackingMode
import app.recipion.shared.shopping.StockUnitCode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

@Serializable
private data class RegistrationCases(val cases: List<Case>) {
    @Serializable
    data class Case(
        val name: String,
        // [欄, 値] を、順に入れる。
        val steps: List<List<String?>>,
        val preferredUnits: Map<String, String> = emptyMap(),
        val existing: Existing? = null,
        val expected: Expected,
    )

    @Serializable
    data class Existing(val name: String, val stockUnitCode: StockUnitCode, val stockUnitLabel: String, val categoryId: String)

    @Serializable
    data class Expected(
        val units: List<String>? = null,
        val allowsCustomUnit: Boolean? = null,
        val presets: Map<String, String>? = null,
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
    )
}

class InventoryRegistrationTest {
    // 選べる単位・よく使う数量・送る中身・断る理由が、Web と同じ。
    @Test
    fun registrationMatchesWeb() {
        for (case in Json.decodeFromString<RegistrationCases>(INVENTORY_REGISTRATION_CASES_JSON).cases) {
            val items = listOfNotNull(case.existing).map {
                InventoryItem("i", it.name, null, it.categoryId, emptyList(), it.stockUnitCode, it.stockUnitLabel, InventoryTrackingMode.Estimated, null)
            }
            val draft = case.steps.fold(InventoryRegistrationDraft()) { draft, (field, value) ->
                val text = value.orEmpty()

                when (field) {
                    "name" -> draft.rename(text, items).withPreferredUnit(memoryOf(case.preferredUnits[text]))
                    "quantity" -> draft.copy(quantityText = text)
                    "unit" -> draft.withUnit(draft.unitOptions.first { it.inputLabel == text })
                    "customUnit" -> draft.withCustomUnit(text)
                    "trackingMode" -> draft.withTrackingMode(Json.decodeFromString("\"$text\""))
                    "category" -> draft.withCategory(value)
                    else -> error("知らない操作です：$field")
                }
            }
            val expected = case.expected

            expected.units?.let { units -> assertEquals(units, draft.unitOptions.map { it.inputLabel }, case.name) }
            expected.allowsCustomUnit?.let { assertEquals(it, draft.allowsCustomUnit, case.name) }
            expected.presets?.let { presets -> assertEquals(presets, draft.presets.associate { it.label to it.text }, case.name) }
            assertEquals(expected.error, draft.errorMessage(), case.name)
            expected.input?.let { assertEquals(it, draft.toRegistration("t", NOW).toInput(), case.name) }
        }
    }

    // 期限の目安は、買ったものを在庫に入れるときと同じ（日付は日本時間）。
    @Test
    fun registrationHasEstimatedLot() {
        val registration = InventoryRegistrationDraft().rename("卵", emptyList()).toRegistration("t", NOW)

        assertEquals(estimateLot("卵", "eggs", acquiredOn = "2026-12-28"), registration.lot)
    }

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
    )

    private companion object {
        const val NOW = "2026-12-27T16:00:00.000Z"
    }
}
