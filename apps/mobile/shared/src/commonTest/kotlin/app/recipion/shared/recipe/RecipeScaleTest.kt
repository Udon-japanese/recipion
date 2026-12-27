package app.recipion.shared.recipe

import app.recipion.shared.config.RECIPE_SCALE_CASES_JSON
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

@Serializable
private data class CaseYield(val prefix: String, val quantity: Double, val suffix: String)

@Serializable
private data class YieldCase(val text: String, val expected: CaseYield?)

@Serializable
private data class ScaledYieldCase(val text: String, val ratio: Double, val expected: String)

@Serializable
private data class WantedInputCase(val text: String, val expected: Double?)

@Serializable
private data class WantedYieldCase(
    val title: String,
    val yieldText: String,
    val scalable: Boolean,
    val chosen: Double?,
    val householdSize: Double?,
    val expected: Double?,
)

@Serializable
private data class CaseItem(val quantity: Double?, val unitLabel: String?, val amountText: String? = null, val scaleWeight: Double = 1.0)

private fun CaseItem.toIngredient() = RecipeIngredient("i", "材料", amountText, quantity, unitLabel, scaleWeight)

@Serializable
private data class AmountCase(val title: String, val item: CaseItem, val ratio: Double, val expected: String?)

@Serializable
private data class CaseTarget(val yieldText: String, val scalable: Boolean = true)

@Serializable
private data class LinkedBatchCase(
    val title: String,
    val need: CaseItem,
    val target: CaseTarget,
    val parentRatio: Double,
    val expected: Double,
    val isFixed: Boolean,
)

@Serializable
private data class ScaleCases(
    val yields: List<YieldCase>,
    val scaledYields: List<ScaledYieldCase>,
    val wantedInputs: List<WantedInputCase>,
    val wantedYields: List<WantedYieldCase>,
    val amounts: List<AmountCase>,
    val linkedBatches: List<LinkedBatchCase>,
)

// Web と同じデータで、同じ結果になること。
class RecipeScaleTest {
    private val cases = Json.decodeFromString<ScaleCases>(RECIPE_SCALE_CASES_JSON)

    @Test
    fun yieldsMatchWeb() {
        for (case in cases.yields) {
            assertEquals(case.expected?.let { RecipeYield(it.prefix, it.quantity, it.suffix) }, parseRecipeYield(case.text), case.text)
        }
        for (case in cases.scaledYields) assertEquals(case.expected, scaleRecipeYieldText(case.text, case.ratio), "$case")
        for (case in cases.wantedInputs) assertEquals(case.expected, parseWantedYieldInput(case.text), "$case")
        for (case in cases.wantedYields) {
            assertEquals(case.expected, resolveWantedYield(case.yieldText, case.scalable, case.chosen, case.householdSize), case.title)
        }
    }

    @Test
    fun amountsMatchWeb() {
        for (case in cases.amounts) {
            assertEquals(case.expected, case.item.toIngredient().scaledAmountText(case.ratio), case.title)
        }
    }

    @Test
    fun linkedBatchesMatchWeb() {
        for (case in cases.linkedBatches) {
            val batch = linkedBatchOf(case.need.toIngredient(), case.target.yieldText, case.target.scalable, case.parentRatio)

            assertEquals(case.expected, batch.ratio, absoluteTolerance = 1e-9, case.title)
            assertEquals(case.isFixed, batch.isFixed, case.title)
        }
    }

    // −／＋ は、1と上限のあいだだけ。
    @Test
    fun stepsWithinLimits() {
        val servings = RecipeYield("", 2.0, "人分")

        listOf(
            Triple(2.0, -1, 1.0),
            Triple(1.0, -1, null),
            Triple(1.5, -1, null),
            Triple(1.5, 1, 2.5),
            Triple(1000.0, 1, null),
        ).forEach { (current, delta, expected) -> assertEquals(expected, YieldControl(servings, current).step(delta), "$current $delta") }
    }
}
