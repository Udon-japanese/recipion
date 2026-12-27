package app.recipion.shared.inventory

import app.recipion.shared.config.INVENTORY_LIST_CASES_JSON
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals

@Serializable
private data class ExpectedSection(val label: String, val rows: List<String>)

@Serializable
private data class Expected(val useSoon: List<String>, val sections: List<ExpectedSection>)

@Serializable
private data class Arrangement(val by: InventoryGroupBy, val query: String, val hideEmpty: Boolean, val expected: Expected)

@Serializable
private data class ListCases(
    val today: String,
    val baseItem: JsonObject,
    val baseLot: JsonObject,
    val items: List<JsonObject>,
    val arrangements: List<Arrangement>,
)

class ArrangeInventoryTest {
    private val cases = Json.decodeFromString<ListCases>(INVENTORY_LIST_CASES_JSON)

    // サーバーの応答の形の JSON から、Web と同じ並び・見出し・読み上げの文になる。
    @Test
    fun arrangementsMatchWeb() {
        val body = JsonArray(
            cases.items.map { item ->
                val lots = item.getValue("lots").jsonArray.map { JsonObject(cases.baseLot + it.jsonObject) }

                JsonObject(cases.baseItem + item + ("lots" to JsonArray(lots)))
            },
        )
        val items = decodeInventoryItems(body.toString())

        for (case in cases.arrangements) {
            val actual = arrangeInventory(items, case.by, case.query, case.hideEmpty, cases.today)

            assertEquals(
                case.expected,
                Expected(
                    useSoon = actual.useSoon.map { "${it.name}（${it.expiry?.useSoonLabel()}）" },
                    sections = actual.sections.map { section -> ExpectedSection(section.label, section.tiles.map { it.spokenLabel() }) },
                ),
                "${case.by}・「${case.query}」・かくす=${case.hideEmpty}",
            )
        }
    }
}
