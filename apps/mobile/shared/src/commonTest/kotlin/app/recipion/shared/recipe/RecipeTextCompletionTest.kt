package app.recipion.shared.recipe

import app.recipion.shared.config.RECIPE_COMPLETION_CASES_JSON
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

@Serializable
private data class CaseLink(val label: String, val targetPublicId: String)

@Serializable
private data class CompletionCases(
    val targets: List<RecipeLinkTarget>,
    val links: List<CaseLink>,
    val users: List<LinkableUser>,
    val recipes: List<OtherRecipeTarget>,
    val names: Names,
    val cases: List<Case>,
) {
    @Serializable
    data class Names(val text: String, val expected: List<String>)

    @Serializable
    data class Case(
        val title: String,
        val text: String,
        val names: List<String> = emptyList(),
        val isComposing: Boolean = false,
        val expected: Expected,
    )

    @Serializable
    data class Expected(val labels: List<String>, val applied: String?, val link: CaseLink?)
}

private val data = Json.decodeFromString<CompletionCases>(RECIPE_COMPLETION_CASES_JSON)

class RecipeTextCompletionTest {
    // Web と同じ候補が出て、入れたあとの文章・カーソル・リンクも同じになる。
    @Test
    fun completesLikeWeb() {
        val sources = RecipeLinkSources(
            targets = data.targets,
            links = data.links.map { RecipeLinkView(it.label, RecipeLinkView.Target(it.targetPublicId, it.label)) },
            users = data.users,
            others = data.recipes,
        )

        for (case in data.cases) {
            val text = case.text.replace("|", "")
            val suggestions = completeRecipeText(text, case.text.indexOf('|'), case.names, sources, case.isComposing)
            val first = suggestions.firstOrNull()

            assertEquals(
                case.expected,
                CompletionCases.Expected(
                    labels = suggestions.map { it.label },
                    applied = first?.apply(text)?.let { (applied, caret) -> applied.replaceRange(caret, caret, "|") },
                    link = first?.link?.let { CaseLink(it.label, it.publicId) },
                ),
                case.title,
            )
        }
    }

    @Test
    fun collectsNamesLikeWeb() = assertEquals(data.names.expected, recipeNamesOf(data.names.text))
}
