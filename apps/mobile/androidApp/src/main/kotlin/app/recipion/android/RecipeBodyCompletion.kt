package app.recipion.android

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.recipion.shared.recipe.RecipeLink
import app.recipion.shared.recipe.RecipeLinkLookupViewModel
import app.recipion.shared.recipe.RecipeLinkSources
import app.recipion.shared.recipe.RecipeLinkTarget
import app.recipion.shared.recipe.RecipeLinkView
import app.recipion.shared.recipe.completeRecipeText
import app.recipion.shared.recipe.otherLinkQueryAt
import app.recipion.shared.recipe.recipeNamesOf

// 本文の補完の候補を並べる、キーボードのすぐ上の帯。
@Composable
internal fun RecipeBodyCompletionBar(
    body: TextFieldValue,
    links: List<RecipeLinkView>,
    linkTargets: List<RecipeLinkTarget>,
    lookup: RecipeLinkLookupViewModel,
    onChange: (body: TextFieldValue, link: RecipeLink?) -> Unit,
) {
    val found by lookup.state.collectAsStateWithLifecycle()
    val caret = body.selection.end
    val otherQuery = if (body.selection.collapsed) otherLinkQueryAt(body.text, caret) else null
    val recipeNames = remember(body.text) { recipeNamesOf(body.text) }
    val isComposing = body.composition != null
    val suggestions = remember(body.text, body.selection, isComposing, links, linkTargets, found) {
        val sources = RecipeLinkSources(linkTargets, links, found.users, found.recipes.values.flatten())

        if (body.selection.collapsed) completeRecipeText(body.text, caret, recipeNames, sources, isComposing) else emptyList()
    }
    val notice = found.notice

    LaunchedEffect(body.text, otherQuery) { lookup.ask(otherQuery) }

    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        if (suggestions.isEmpty() && otherQuery != null && notice != null) {
            Text(notice, style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))
            return@Surface
        }

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            suggestions.forEach { suggestion ->
                SuggestionChip(
                    onClick = {
                        val (text, nextCaret) = suggestion.apply(body.text)

                        onChange(TextFieldValue(text, TextRange(nextCaret)), suggestion.link)
                    },
                    label = { Text(suggestion.label) },
                )
            }

            if (suggestions.isEmpty()) {
                // [[ を入れると、自分のレシピが候補に出る。
                SuggestionChip(
                    onClick = {
                        val text = body.text.replaceRange(body.selection.min, body.selection.max, LINK_OPENER)

                        onChange(TextFieldValue(text, TextRange(body.selection.min + LINK_OPENER.length)), null)
                    },
                    label = { Text("レシピをリンク") },
                )
            }
        }
    }
}

private const val LINK_OPENER = "[["
