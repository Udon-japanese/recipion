package app.recipion.shared.ingredient

import app.recipion.shared.config.INGREDIENT_LINE_CASES_JSON
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@Serializable
private data class Line(
    val input: String,
    val status: String,
    val name: String,
    val amountText: String?,
    val quantity: Double?,
    val unitLabel: String?,
)

@Serializable
private data class LineGroup(val title: String, val lines: List<Line>)

@Serializable
private data class LineCases(val parse: List<LineGroup>)

class ParseIngredientLineTest {
    @Test
    fun ingredientLinesMatchWeb() {
        for (group in Json.decodeFromString<LineCases>(INGREDIENT_LINE_CASES_JSON).parse) {
            for (line in group.lines) {
                val expected = ParsedIngredientLine(line.name, line.amountText, line.quantity, line.unitLabel)

                assertEquals(expected, parseIngredientLine(line.input), "${group.title}：${line.input}")
            }
        }
        assertNull(parseIngredientLine("　 "))
    }
}
