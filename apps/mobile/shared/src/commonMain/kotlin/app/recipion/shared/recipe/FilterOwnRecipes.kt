package app.recipion.shared.recipe

import app.recipion.shared.config.recipeData
import app.recipion.shared.ingredient.toHiragana
import app.recipion.shared.ingredient.whitespaces
import app.recipion.shared.text.compareJapanese
import app.recipion.shared.text.normalizeNfkc

// 絞り込みに選ぶタグ。公開用と個人用は、同じ文字でも別のもの。
sealed interface RecipeTagFilter {
    val label: String

    data class Public(val id: String, override val label: String) : RecipeTagFilter

    data class Personal(override val label: String) : RecipeTagFilter
}

private fun toComparable(text: String): String = toHiragana(normalizeNfkc(text).lowercase())

private fun parseRecipeSearchTerms(query: String): List<String> =
    normalizeNfkc(query)
        .split(whitespaces)
        .map { it.take(recipeData.search.maxTermLength) }
        .filter { it.isNotEmpty() }
        .distinct()
        .take(recipeData.search.maxTerms)

private fun RecipeSummary.has(filter: RecipeTagFilter): Boolean = when (filter) {
    is RecipeTagFilter.Public -> filter.id in publicTags
    is RecipeTagFilter.Personal -> filter.label in personalTags
}

// 自分のレシピを絞り込む（順番は変えない）。Web の filterOwnRecipes と同じ決まり。
internal fun filterOwnRecipes(
    recipes: List<RecipeSummary>,
    query: String,
    tagFilters: Collection<RecipeTagFilter>,
): List<RecipeSummary> {
    val terms = parseRecipeSearchTerms(query).map(::toComparable)

    return recipes.filter { recipe ->
        if (!tagFilters.all(recipe::has)) return@filter false
        if (terms.isEmpty()) return@filter true

        val texts = (listOf(recipe.name) + recipe.publicTags.mapNotNull(::publicRecipeTagLabel) + recipe.personalTags)
            .map(::toComparable)

        terms.all { term -> texts.any { term in it } }
    }
}

// 自分のレシピで使われているタグ。公開用は語の一覧の順、個人用は使っているレシピの多い順（同じ数なら名前の順）。
internal fun collectOwnRecipeTags(recipes: List<RecipeSummary>): List<RecipeTagFilter> {
    val usedPublicTags = recipes.flatMapTo(mutableSetOf()) { it.publicTags }
    val personalCounts = recipes.flatMap { it.personalTags }.groupingBy { it }.eachCount()

    return recipeData.publicTags.filter { it.id in usedPublicTags }.map { RecipeTagFilter.Public(it.id, it.label) } +
        personalCounts.entries
            .sortedWith { a, b -> if (a.value == b.value) compareJapanese(a.key, b.key) else b.value - a.value }
            .map { RecipeTagFilter.Personal(it.key) }
}
