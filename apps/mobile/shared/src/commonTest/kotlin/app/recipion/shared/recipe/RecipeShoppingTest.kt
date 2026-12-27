package app.recipion.shared.recipe

import app.recipion.shared.shopping.BranchSide
import app.recipion.shared.shopping.CategoryAssignment
import app.recipion.shared.shopping.ShoppingItem
import app.recipion.shared.shopping.ShoppingItemDraft
import app.recipion.shared.shopping.ShoppingItemMemory
import app.recipion.shared.shopping.ShoppingItemStatus
import app.recipion.shared.shopping.ShoppingMemoData
import app.recipion.shared.shopping.createShoppingItem
import kotlin.test.Test
import kotlin.test.assertEquals

private const val NOW = "2026-12-27T00:00:00.000Z"

private fun item(id: String, order: Double, status: ShoppingItemStatus = ShoppingItemStatus.Pending): ShoppingItem =
    createShoppingItem(ShoppingItemDraft(id), ShoppingMemoData(), NOW) { id }.copy(sortOrder = order, status = status)

private fun choice(amount: String, duplicate: String, action: String, memoItemId: String? = null, quantity: Int = 1, recommended: Boolean = true) =
    """{"amountMode":"$amount","duplicateMode":"$duplicate","action":"$action","memoItemId":${memoItemId?.let { "\"$it\"" }},""" +
        """"quantity":$quantity,"unitLabel":"個","isRecommended":$recommended,"notes":[]}"""

private fun row(name: String, vararg choices: String) =
    """{"id":"$name","name":"$name","amountText":null,"sectionTitle":null,"isOutOfStock":false,"notes":[],"choices":[${choices.joinToString()}]}"""

private fun plan(vararg rows: String) = decodeRecipeShoppingPlan("""{"notices":[],"problem":null,"rows":[${rows.joinToString()}]}""")

class RecipeShoppingTest {
    private val memo = ShoppingMemoData(
        items = listOf(
            item("卵", 1.0),
            item("酒", 2.0, ShoppingItemStatus.Purchased),
            item("塩", 7.0).copy(branchId = "b", branchSide = BranchSide.Then),
        ),
        itemMemories = listOf(ShoppingItemMemory("牛乳", 2.0, "本", null, CategoryAssignment.Manual, usedAt = 1.0)),
    )

    // サーバーに送るのは、まだ買っていない一覧の項目だけ（条件つきのメモの中は、買うと決まっていない）。
    @Test
    fun sendsOnlyListedItems() {
        val request = recipeShoppingRequest("r", 4.0, memo)

        assertEquals(listOf("卵"), request.memoItems.map { it.name })
        assertEquals(listOf(RecipeShoppingRequest.UsualAmount("牛乳", 2.0, "本")), request.usualAmounts)
    }

    // 選んだものだけを、最後に順に足すか、数量を変える。消した・買った項目は、変えない。
    @Test
    fun writesSelectedRows() {
        val plan = plan(
            row("牛乳", choice("usual", "max", "add", quantity = 3)),
            row("卵", choice("usual", "max", "update", "卵", quantity = 5), choice("usual", "skip", "keep")),
            row("酒", choice("usual", "max", "update", "酒", quantity = 9)),
            row("パン", choice("usual", "max", "add")),
            row("米", choice("usual", "max", "add")),
            row("油", choice("usual", "max", "add", recommended = false)),
        )
        val rows = plan.rowsFor(AmountMode.USUAL, DuplicateMode.MAX, mapOf("米" to false))
        var count = 0
        val put = recipeShoppingChange(rows, memo, NOW) { "id-${count++}" }.put.filterIsInstance<ShoppingItem>()

        assertEquals(
            listOf(Triple("牛乳", 3.0, 8.0), Triple("卵", 5.0, 1.0), Triple("パン", 1.0, 9.0)),
            put.map { Triple(it.name, it.quantity, it.sortOrder) },
        )
        // 「カテゴリなし」を自分で選んだことも、引き継ぐ。
        assertEquals(null to CategoryAssignment.Manual, put.first().run { categoryId to categoryAssignment })
    }

    // メモのままにする材料は、チェックを付けても入れない。
    @Test
    fun keptRowsCannotBeChecked() {
        val rows = plan(row("卵", choice("usual", "skip", "keep"))).rowsFor(AmountMode.USUAL, DuplicateMode.SKIP, mapOf("卵" to true))

        assertEquals(listOf(false to false), rows.map { it.canCheck to it.isChecked })
        assertEquals(emptyList(), recipeShoppingChange(rows, memo, NOW).put)
    }
}
