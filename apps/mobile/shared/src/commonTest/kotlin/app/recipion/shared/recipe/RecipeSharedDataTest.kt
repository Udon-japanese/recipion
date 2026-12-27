package app.recipion.shared.recipe

import app.recipion.shared.api.gen.RecipeCookEntry
import app.recipion.shared.config.RECIPE_COOK_DAYS_CASES_JSON
import app.recipion.shared.config.RECIPE_DATES_CASES_JSON
import app.recipion.shared.config.RECIPE_LIST_CASES_JSON
import app.recipion.shared.config.RECIPE_SHARE_CASES_JSON
import app.recipion.shared.config.RECIPE_TEXT_CASES_JSON
import app.recipion.shared.config.RECIPE_VIEW_EXAMPLE_JSON
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@Serializable
private data class CookDaysCase(val entries: List<Entry>, val days: List<Day>) {
    @Serializable
    data class Entry(val id: String, val cookedAt: String)

    @Serializable
    data class Day(val label: String, val ids: List<String>)
}

@Serializable
private data class ShareCases(val share: Share, val cases: List<Case>) {
    @Serializable
    data class Share(val recipeName: String, val publicId: String, val passphrase: String, val url: String, val text: String)

    @Serializable
    data class Case(val title: String, val text: String, val publicId: String?, val passphrase: String?)
}

@Serializable
private data class ListedRecipe(val name: String, val publicTags: List<String>, val personalTags: List<String>)

@Serializable
private data class CaseTag(val kind: String, val tag: String) {
    fun toFilter() = if (kind == "public") RecipeTagFilter.Public(tag, checkNotNull(publicRecipeTagLabel(tag))) else RecipeTagFilter.Personal(tag)
}

@Serializable
private data class FilterCase(val title: String, val query: String, val tags: List<CaseTag>, val expected: List<String>)

@Serializable
private data class UsedTags(val publicTags: List<String>, val personalTags: List<String>)

@Serializable
private data class ListCases(val recipes: List<ListedRecipe>, val usedTags: UsedTags, val filters: List<FilterCase>)

@Serializable
private data class CasePart(val type: String, val text: String, val publicId: String? = null)

@Serializable
private data class TextCase(val text: String, val parts: List<CasePart>)

@Serializable
private data class TextCases(val linkViews: List<RecipeLinkView>, val cases: List<TextCase>)

@Serializable
private data class CaseDate(val label: String, val date: String)

@Serializable
private data class DatesCase(val title: String, val dates: RecipeDates, val expected: List<CaseDate>)

// Web と同じデータで、同じ結果になること。
class RecipeSharedDataTest {
    private val listCases = Json.decodeFromString<ListCases>(RECIPE_LIST_CASES_JSON)
    private val recipes = listCases.recipes.map {
        RecipeSummary(it.name, it.name, "2人分", RecipeVisibility.Private, it.publicTags, it.personalTags, createdAt = "")
    }

    @Test
    fun filtersMatchWeb() {
        for (case in listCases.filters) {
            assertEquals(case.expected, filterOwnRecipes(recipes, case.query, case.tags.map { it.toFilter() }).map { it.name }, case.title)
        }
    }

    // 語の一覧にない公開用のタグ（アプリより新しい語）は、出さない。
    @Test
    fun usedTagsMatchWeb() {
        val withUnknown = recipes + recipes.first().copy(publicTags = listOf("newer_tag"), personalTags = emptyList())
        val tags = collectOwnRecipeTags(withUnknown)

        assertEquals(listCases.usedTags.publicTags, tags.filterIsInstance<RecipeTagFilter.Public>().map { it.id })
        assertEquals(listCases.usedTags.personalTags, tags.filterIsInstance<RecipeTagFilter.Personal>().map { it.label })
    }

    @Test
    fun textPartsMatchWeb() {
        val cases = Json.decodeFromString<TextCases>(RECIPE_TEXT_CASES_JSON)

        for (case in cases.cases) {
            val parts = recipeTextParts(case.text, cases.linkViews).map { part ->
                when (part) {
                    is RecipeTextPart.Plain -> CasePart("text", part.text)
                    is RecipeTextPart.Link -> CasePart("link", part.text, part.publicId)
                    is RecipeTextPart.Missing -> CasePart("missing", part.text)
                }
            }

            assertEquals(case.parts, parts, case.text)
        }
    }

    @Test
    fun datesMatchWeb() {
        for (case in Json.decodeFromString<List<DatesCase>>(RECIPE_DATES_CASES_JSON)) {
            assertEquals(case.expected.map { "${it.label}：${it.date}" }, case.dates.labels, case.title)
        }
    }

    // 共有の文は Web と同じ形になる。リンクと文を、いっしょに貼っても、リンクだけでも読める。
    @Test
    fun readsSharedLinks() {
        val data = Json.decodeFromString<ShareCases>(RECIPE_SHARE_CASES_JSON)
        val shared = SharedRecipeLink(data.share.publicId, data.share.passphrase)

        val written = with(data.share) { unlistedShareText(url.substringBefore("/recipes/"), publicId, recipeName, passphrase) }

        assertEquals("${data.share.text}\n${data.share.url}", written)
        assertEquals(listOf(shared, shared), listOf(data.share.url, written).map(::parseSharedRecipeLink))

        for (case in data.cases) {
            assertEquals(case.publicId?.let { SharedRecipeLink(it, case.passphrase) }, parseSharedRecipeLink(case.text), case.title)
        }
    }

    @Test
    fun cookDaysMatchWeb() {
        val case = Json.decodeFromString<CookDaysCase>(RECIPE_COOK_DAYS_CASES_JSON)
        val entries = case.entries.map { RecipeCookEntry(it.id, it.cookedAt, it.id, null, "", null) }

        assertEquals(case.days, groupCooksByDay(entries).map { day -> CookDaysCase.Day(day.label, day.entries.map { it.id }) })
    }

    // サーバーの契約に合う例を、手で書いた型で読める。
    @Test
    fun readsViewExample() {
        val view = checkNotNull(decodeRecipeView(RECIPE_VIEW_EXAMPLE_JSON))

        assertEquals(
            listOf(
                RecipeIngredient("i1", "玉ねぎ", "2個", 2.0, "個"),
                RecipeIngredientGroup("g1", "A", listOf(RecipeIngredient("i2", "塩", null), RecipeIngredient("i3", "しょうゆ", "大さじ1", 1.0, "大さじ", scaleWeight = 0.8))),
            ),
            view.recipe.ingredients,
        )
        assertEquals(listOf("主菜"), view.recipe.publicTagLabels)
        assertEquals("全体公開", view.recipe.visibility.label)
        assertEquals(RecipeView.Author("れしぴょなー", "recipyo"), view.author)
        assertEquals("材料・作り方", (view.parent as? RecipeParent.Visible)?.changedLabel)
        assertNull(decodeRecipeView("null"))
    }
}
