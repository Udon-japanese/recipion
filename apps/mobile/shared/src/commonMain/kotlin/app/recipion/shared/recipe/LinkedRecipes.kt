package app.recipion.shared.recipe

import app.recipion.shared.config.recipeData

private val rules get() = recipeData.linkedRecipe

// 名前がリンクだけの材料の、リンク先（その場で開いて、材料を見せるもの）。
private fun RecipeIngredient.linkTargetId(linkViews: List<RecipeLinkView>): String? =
    (recipeTextParts(name, linkViews).singleOrNull() as? RecipeTextPart.Link)?.publicId

// 材料のリンク先のレシピの ID（自分自身は除く）。
internal fun Recipe.linkedIngredientIds(): List<String> =
    ingredients.flatMap { node ->
        when (node) {
            is RecipeIngredient -> listOf(node)
            is RecipeIngredientGroup -> node.children
        }
    }.mapNotNull { it.linkTargetId(linkViews) }.distinct().filter { it != publicId }.take(rules.maxTargets)

// リンク先の、何回分を使うか。分からないときは、1回分。
private fun linkedRecipeRatio(ingredient: RecipeIngredient, targetYieldText: String): Double {
    val quantity = ingredient.quantity?.takeIf { it.isFinite() && it > 0 } ?: return 1.0
    val unit = ingredient.unitLabel

    if (unit == null || unit in rules.batchUnits) return quantity

    return parseRecipeYield(targetYieldText)
        ?.takeIf { normalizeYieldUnit(unit) == normalizeYieldUnit(it.suffix) }
        ?.let { quantity / it.quantity }
        ?: 1.0
}

// isFixed は、1回分でない量が要るのに、リンク先が「この分量で作る」ため、1回分のままにしているか。
internal data class LinkedBatch(val ratio: Double, val isFixed: Boolean)

// リンク先を、何回分作るか。Web の linkedRecipeBatchRatio と同じ決まり。
internal fun linkedBatchOf(ingredient: RecipeIngredient, targetYieldText: String, scalable: Boolean, parentRatio: Double): LinkedBatch {
    val wanted = weightedRatio(parentRatio, ingredient.scaleWeight) * linkedRecipeRatio(ingredient, targetYieldText)

    return if (scalable) LinkedBatch(wanted, isFixed = false) else LinkedBatch(1.0, isFixed = wanted != 1.0)
}

// 1つのレシピの材料を、ratio 倍で見せるもの。
// リンク先の材料は、開くまで作らない（レシピ同士がリンクし合うと、組み合わせが増え続けるため）。
data class RecipeIngredientList(
    val recipe: Recipe,
    val ratio: Double,
    private val linkedRecipes: Map<String, Recipe>,
    // 何段目のリンク先か（開いたレシピ自身は 0）。
    val depth: Int = 0,
    // 表示している途中のレシピ（輪になっていないかを調べる）。
    private val shownIds: Set<String> = setOf(recipe.publicId),
) {
    // その場で開けないとき（リンクでない・読めていない・上で表示済み）は null。
    fun linkedOf(ingredient: RecipeIngredient): LinkedIngredients? {
        val target = ingredient.linkTargetId(recipe.linkViews)?.takeIf { it !in shownIds }?.let(linkedRecipes::get) ?: return null
        val batch = linkedBatchOf(ingredient, target.yieldText, target.scalable, ratio)

        return LinkedIngredients(
            RecipeIngredientList(target, batch.ratio, linkedRecipes, depth + 1, shownIds + target.publicId),
            isFixedBatch = batch.isFixed,
        )
    }

    fun isShownAbove(ingredient: RecipeIngredient): Boolean = ingredient.linkTargetId(recipe.linkViews) in shownIds

    // チェックできる行（その場で開くリンクの行は、中の材料をチェックする）。
    fun checkableIds(group: RecipeIngredientGroup): List<String> = group.children.filter { linkedOf(it) == null }.map { it.id }
}

data class LinkedIngredients(val list: RecipeIngredientList, val isFixedBatch: Boolean) {
    val isInitiallyOpen: Boolean get() = list.depth <= rules.initiallyOpenDepth

    // このレシピを開くときの、できあがりの数。数のない量・量を変えないレシピでは null。
    val wantedYield: Double?
        get() = list.recipe.takeIf { it.scalable }?.let { parseRecipeYield(it.yieldText) }?.let { toFixed(it.quantity * list.ratio, 3) }
}
