package app.recipion.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.recipion.shared.recipe.Recipe
import app.recipion.shared.recipe.RecipeDetailViewModel
import app.recipion.shared.recipe.RecipeIngredient
import app.recipion.shared.recipe.RecipeIngredientGroup
import app.recipion.shared.recipe.RecipeTextPart
import app.recipion.shared.recipe.RecipeView
import app.recipion.shared.recipe.label
import app.recipion.shared.recipe.recipeTextParts

@Composable
fun RecipeDetailScreen(viewModel: RecipeDetailViewModel, onOpen: (publicId: String) -> Unit, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose {}
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TextButton(onClick = onBack) { Text("← 戻る") }

        if (state.isLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

        state.cachedAt?.let { CachedNotice("レシピ", it, state.isOffline) }

        state.errorMessage?.let {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(it, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = viewModel::refresh) { Text("もう一度読み込む") }
            }
        }

        if (state.isMissing) {
            Text("レシピが見つかりません。削除されたか、見られなくなっています。", modifier = Modifier.padding(16.dp))
        }

        state.view?.let { RecipeBody(it, onOpen) }
    }
}

private enum class RecipePane(val label: String) {
    Prepare("そろえる"),
    Cook("作りかた"),
}

@Composable
private fun RecipeBody(view: RecipeView, onOpen: (publicId: String) -> Unit) {
    val recipe = view.recipe
    val hasPrepare = recipe.ingredients.isNotEmpty() || recipe.preparations.isNotEmpty()
    val hasCook = recipe.instructions.isNotEmpty() || recipe.note.isNotEmpty() || recipe.sourceUrl != null
    var selected by rememberSaveable { mutableStateOf(RecipePane.Prepare) }
    val pane = if (hasPrepare && hasCook) selected else if (hasCook) RecipePane.Cook else RecipePane.Prepare

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        RecipeHeading(view)

        if (hasPrepare && hasCook) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                RecipePane.entries.forEachIndexed { index, entry ->
                    SegmentedButton(
                        selected = pane == entry,
                        onClick = { selected = entry },
                        shape = SegmentedButtonDefaults.itemShape(index, RecipePane.entries.size),
                        label = { Text(entry.label) },
                    )
                }
            }
        }

        when {
            !hasPrepare && !hasCook -> Text("まだ中身がありません。")
            pane == RecipePane.Prepare -> PreparePane(recipe, onOpen)
            else -> CookPane(recipe, onOpen)
        }
    }
}

@Composable
private fun RecipeHeading(view: RecipeView) {
    val recipe = view.recipe
    val tags = recipe.publicTagLabels + recipe.personalTags.map { "$it（自分だけ）" }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(recipe.name, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
        Text(
            if (view.isOwn) recipe.visibility.label else "${view.author.name}（@${view.author.handle}）",
            style = MaterialTheme.typography.bodySmall,
        )
        if (tags.isNotEmpty()) Text("タグ：${tags.joinToString("、")}", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun PreparePane(recipe: Recipe, onOpen: (publicId: String) -> Unit) {
    if (recipe.ingredients.isNotEmpty()) {
        RecipeSection("材料（${recipe.yieldText}）") {
            recipe.ingredients.forEach { node ->
                when (node) {
                    is RecipeIngredient -> IngredientRow(node, recipe, onOpen)
                    is RecipeIngredientGroup -> {
                        Text(
                            node.name,
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(top = 8.dp).semantics { heading() },
                        )
                        node.children.forEach { IngredientRow(it, recipe, onOpen, modifier = Modifier.padding(start = 12.dp)) }
                    }
                }
            }
        }
    }

    if (recipe.preparations.isNotEmpty()) {
        RecipeSection("下準備") {
            recipe.preparations.forEach { MarkedLine("・", it.text, recipe, onOpen) }
        }
    }
}

@Composable
private fun CookPane(recipe: Recipe, onOpen: (publicId: String) -> Unit) {
    if (recipe.instructions.isNotEmpty()) {
        RecipeSection("作り方") {
            recipe.instructions.forEachIndexed { index, step -> MarkedLine("${index + 1}.", step.text, recipe, onOpen) }
        }
    }

    if (recipe.note.isNotEmpty()) {
        RecipeSection("メモ") { RecipeText(recipe.note, recipe, onOpen) }
    }

    recipe.sourceUrl?.let { url ->
        RecipeSection("引用元") {
            Text(buildAnnotatedString { withLink(LinkAnnotation.Url(url, linkStyles())) { append(url) } })
        }
    }
}

@Composable
private fun RecipeSection(title: String, content: @Composable () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            content()
        }
    }
}

@Composable
private fun IngredientRow(
    ingredient: RecipeIngredient,
    recipe: Recipe,
    onOpen: (publicId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        RecipeText(ingredient.name, recipe, onOpen, modifier = Modifier.weight(1f))
        ingredient.amountText?.let { Text(it) }
    }
}

@Composable
private fun MarkedLine(mark: String, text: String, recipe: Recipe, onOpen: (publicId: String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(mark)
        RecipeText(text, recipe, onOpen)
    }
}

// 本文。[[ラベル]] は、リンク先のレシピの名前にして、押すと開く。
@Composable
private fun RecipeText(text: String, recipe: Recipe, onOpen: (publicId: String) -> Unit, modifier: Modifier = Modifier) {
    val styles = linkStyles()
    val content: AnnotatedString = buildAnnotatedString {
        recipeTextParts(text, recipe.linkViews).forEach { part ->
            when (part) {
                is RecipeTextPart.Link ->
                    withLink(LinkAnnotation.Clickable(part.publicId, styles) { onOpen(part.publicId) }) { append(part.text) }
                is RecipeTextPart.Plain, is RecipeTextPart.Missing -> append(part.text)
            }
        }
    }

    SelectionContainer(modifier = modifier) { Text(content) }
}

@Composable
private fun linkStyles() = TextLinkStyles(
    SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline),
)
