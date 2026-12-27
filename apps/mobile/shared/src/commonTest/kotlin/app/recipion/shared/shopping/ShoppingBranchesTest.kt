package app.recipion.shared.shopping

import app.recipion.shared.config.SHOPPING_BRANCH_CASES_JSON
import app.recipion.shared.config.shoppingData
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@Serializable
private data class BranchItem(val name: String, val branch: String?, val side: BranchSide?, val sortOrder: Double)

@Serializable
private data class DecideCase(
    val title: String,
    val side: BranchSide,
    val items: List<BranchItem>,
    val released: List<String>,
    val discarded: List<String>,
)

@Serializable
private data class DescribeCase(
    val name: String?,
    val quantity: Double,
    val unitLabel: String?,
    val store: String?,
    val condition: String,
    val expected: String,
)

@Serializable
private data class BranchCases(val decide: List<DecideCase>, val describe: List<DescribeCase>)

private const val T = "2026-12-27T00:00:00.000Z"
private const val T2 = "2026-12-27T01:00:00.000Z"

private fun branch(id: String) = ShoppingBranch(id, "売っていたら", null, null, 0, T)

private fun memoOf(items: List<BranchItem>) = ShoppingMemoData(
    branches = listOf(branch("b1"), branch("b2")),
    items = items.map {
        createShoppingItem(ShoppingItemDraft(it.name, storeId = "A"), ShoppingMemoData(), T) { it.name }
            .copy(branchId = it.branch, branchSide = it.side, sortOrder = it.sortOrder)
    },
)

class ShoppingBranchesTest {
    private val cases = Json.decodeFromString<BranchCases>(SHOPPING_BRANCH_CASES_JSON)

    @Test
    fun decisionsMatchWeb() {
        for (case in cases.decide) {
            val memo = memoOf(case.items)
            val change = decideBranchChange(memo, "b1", case.side, T2)
            val start = memo.items.single { it.branchId == null }.sortOrder + 1

            assertEquals(
                case.released.mapIndexed { index, name ->
                    memo.items.single { it.id == name }
                        .copy(branchId = null, branchSide = null, sortOrder = start + index, updatedAt = T2)
                },
                change.put,
                case.title,
            )
            assertEquals((case.discarded + "b1").toSet(), change.delete.map { it.recordId }.toSet(), case.title)
            // 元に戻すと、分岐と、中の項目が、決める前と同じになる。
            assertEquals(
                memo.items.filter { it.branchId == "b1" }.toSet<ShoppingRecordData>() + branch("b1"),
                undoDecisionChange(memo, "b1").put.toSet(),
                case.title,
            )
        }
    }

    @Test
    fun titlesMatchWeb() {
        for (case in cases.describe) {
            val item = case.name?.let { describeBranchItem(it, case.quantity, case.unitLabel) }

            assertEquals(case.expected, describeBranchCondition(item, case.store, case.condition))
        }
    }

    // 作った条件つきのメモは、条件の材料と結びつき、消すと、中の項目も消える。
    @Test
    fun createdBranchOwnsItsItems() {
        val ids = mutableListOf("branch", "item")
        val change = createBranchChange(ShoppingBranchFields(" 安ければ ", "", " カレー "), ShoppingItemDraft("卵"), ShoppingMemoData(), T) { ids.removeAt(0) }
        val created = change.put.filterIsInstance<ShoppingBranch>().single()
        val item = change.put.filterIsInstance<ShoppingItem>().single()

        assertEquals(ShoppingBranch("branch", "安ければ", null, "カレー", 0, T), created)
        assertEquals("branch" to BranchSide.Condition, item.branchId to item.branchSide)

        val memo = ShoppingMemoData(items = listOf(item, item.copy(id = "other", branchId = null)), branches = listOf(created))

        assertEquals(listOf(created, item), removeBranchChange(memo, "branch").delete)
    }

    @Test
    fun limitsAreChecked() {
        val rules = shoppingData.branches

        assertNull(ShoppingBranchFields("あ".repeat(rules.maxConditionLength), "あ".repeat(rules.maxLabelLength)).errorMessage())
        assertNotNull(ShoppingBranchFields(" ").errorMessage())
        assertNotNull(ShoppingBranchFields("あ".repeat(rules.maxConditionLength + 1)).errorMessage())
        assertNotNull(ShoppingBranchFields(elseLabel = "あ".repeat(rules.maxLabelLength + 1)).errorMessage())
        assertNull(tooManyBranchesError(ShoppingMemoData(branches = List(rules.max - 1) { branch("$it") })))
        assertNotNull(tooManyBranchesError(ShoppingMemoData(branches = List(rules.max) { branch("$it") })))
    }
}
