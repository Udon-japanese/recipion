package app.recipion.shared.recipe

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun linkTo(id: String, amount: Double? = null, unit: String? = null) = RecipeIngredient("to-$id", "[[$id]]", null, amount, unit)

private fun recipe(id: String, vararg ingredients: RecipeIngredientNode) = Recipe(
    publicId = id,
    name = id,
    yieldText = "2人分",
    ingredients = ingredients.toList(),
    preparations = emptyList(),
    instructions = emptyList(),
    note = "",
    sourceUrl = null,
    linkViews = listOf("a", "b", "c", "unread").map { RecipeLinkView(it, RecipeLinkView.Target(it, it)) },
)

class LinkedRecipesTest {
    private val salt = RecipeIngredient("salt", "塩", null)

    // リンク先を、要る量で開く。輪になったところと、読めていないレシピは開かない。
    @Test
    fun opensLinkedIngredients() {
        val toA = linkTo("a")
        val toB = linkTo("b", 1.0, "人分")
        val toUnread = linkTo("unread")
        val group = RecipeIngredientGroup("g", "A", listOf(salt, toB, toUnread))
        val list = RecipeIngredientList(recipe("a", group), ratio = 2.0, mapOf("b" to recipe("b", toA, linkTo("c")), "c" to recipe("c", salt)))
        val linked = assertNotNull(list.linkedOf(toB))

        assertEquals(1.0, linked.list.ratio)
        assertEquals(2.0, linked.wantedYield)
        assertTrue(linked.isInitiallyOpen)
        assertNull(linked.list.linkedOf(toA))
        assertTrue(linked.list.isShownAbove(toA))
        assertFalse(linked.list.isShownAbove(salt))
        assertEquals(2, linked.list.linkedOf(linkTo("c"))?.list?.depth)
        assertNull(list.linkedOf(toUnread))
        assertEquals(listOf("salt", toUnread.id), list.checkableIds(group))
    }

    // 文の途中のリンク・自分自身・重なりは、読みにいかない。
    @Test
    fun collectsLinkedIds() {
        val ids = recipe(
            "a",
            linkTo("a"),
            linkTo("b"),
            RecipeIngredientGroup("g", "A", listOf(linkTo("b"), linkTo("c"), RecipeIngredient("x", "[[unread]]の残り", null))),
        ).linkedIngredientIds()

        assertEquals(listOf("b", "c"), ids)
    }
}
