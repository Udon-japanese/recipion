package app.recipion.android

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.recipion.shared.api.gen.PublicRecipeSummary
import app.recipion.shared.recipe.PublicRecipesUiState
import app.recipion.shared.recipe.PublicRecipesViewModel
import app.recipion.shared.recipe.RecipeTagFilter
import app.recipion.shared.recipe.SharedRecipeLink
import app.recipion.shared.recipe.label
import app.recipion.shared.recipe.maxPublicSearchTags
import app.recipion.shared.recipe.parseSharedRecipeLink
import app.recipion.shared.recipe.publicTagCategories
import app.recipion.shared.recipe.tagLabels

// みんなのレシピ（全体公開）の検索と一覧。
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PublicRecipes(
    viewModel: PublicRecipesViewModel,
    listState: LazyListState,
    onOpen: (publicId: String) -> Unit,
    onOpenLink: (SharedRecipeLink) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    var isTagSheetOpen by rememberSaveable { mutableStateOf(false) }
    var isLinkDialogOpen by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(viewModel) { viewModel.start() }

    fun search() {
        focus.clearFocus()
        viewModel.submit()
    }

    if (isTagSheetOpen) {
        TagSheet(state.search.tags.toSet(), onClose = { isTagSheetOpen = false }, onChoose = viewModel::chooseTags)
    }
    if (isLinkDialogOpen) {
        SharedLinkDialog(onClose = { isLinkDialogOpen = false }, onOpen = onOpenLink)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (state.isLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HeldTextField(
                state.typedQuery,
                viewModel::type,
                label = "レシピ名・材料で探す",
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { search() }),
                modifier = Modifier.weight(1f),
            )
            Button(onClick = ::search) { Text("探す") }
        }

        FlowRow(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip(onClick = { isTagSheetOpen = true }, label = { Text("タグで絞る") })
            state.search.tags.forEach { tag ->
                FilterChip(
                    selected = true,
                    onClick = { viewModel.chooseTags(state.search.tags.toSet() - tag) },
                    label = { Text(tag.label) },
                    modifier = Modifier.semantics { contentDescription = "${tag.label}の絞り込みを外す" },
                )
            }
            AssistChip(onClick = { isLinkDialogOpen = true }, label = { Text("リンクから開く") })
        }

        state.errorMessage?.let {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                Text(it, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = viewModel::retry) { Text("もう一度読み込む") }
            }
        }

        PublicRecipeRows(state, listState, onOpen, onLoadMore = viewModel::loadMore)
    }
}

@Composable
private fun PublicRecipeRows(state: PublicRecipesUiState, listState: LazyListState, onOpen: (publicId: String) -> Unit, onLoadMore: () -> Unit) {
    val recipes = state.recipes ?: return

    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
        items(recipes, key = { it.publicId }) { recipe ->
            PublicRecipeRow(recipe, onOpen)
            HorizontalDivider()
        }

        if (recipes.isEmpty()) {
            item(key = "empty") { Text(state.emptyMessage, modifier = Modifier.padding(16.dp)) }
        }

        if (state.hasMore) {
            item(key = "more") {
                OutlinedButton(onClick = onLoadMore, enabled = !state.isLoading, modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("もっと見る")
                }
            }
        }
    }
}

@Composable
private fun PublicRecipeRow(recipe: PublicRecipeSummary, onOpen: (publicId: String) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().clickable { onOpen(recipe.publicId) }.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(recipe.name)
        recipe.ingredientPreview.label()?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        Text(
            (listOf(recipe.yieldText, recipe.authorName).filter { it.isNotEmpty() } + recipe.tagLabels()).joinToString("・"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// 公開用のタグを、種類ごとに並べて選ぶ。
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PublicTagChoices(selected: Set<RecipeTagFilter.Public>, max: Int, onChange: (Set<RecipeTagFilter.Public>) -> Unit) {
    publicTagCategories.forEach { category ->
        Text(category.label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.semantics { heading() })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            category.tags.forEach { tag ->
                val isSelected = tag in selected

                FilterChip(
                    selected = isSelected,
                    onClick = { onChange(if (isSelected) selected - tag else selected + tag) },
                    enabled = isSelected || selected.size < max,
                    label = { Text(tag.label) },
                )
            }
        }
    }
}

// 選んだタグは、「この条件で探す」を押すまで使わない。
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun TagSheet(current: Set<RecipeTagFilter.Public>, onClose: () -> Unit, onChoose: (Set<RecipeTagFilter.Public>) -> Unit) {
    var selected by remember { mutableStateOf(current) }

    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            Text("タグで絞る", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            Text("選んだタグを、すべて持つレシピを探します（${maxPublicSearchTags}つまで）。", style = MaterialTheme.typography.bodySmall)

            Column(modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
                PublicTagChoices(selected, maxPublicSearchTags, onChange = { selected = it })
            }

            Button(onClick = { onClose(); onChoose(selected) }, modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                Text("この条件で探す")
            }
        }
    }
}

// 教えてもらったリンク（限定公開のレシピは、パスフレーズも入っている）を貼って開く。
@Composable
private fun SharedLinkDialog(onClose: () -> Unit, onOpen: (SharedRecipeLink) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var isUnreadable by rememberSaveable { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("リンクから開く") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it
                    isUnreadable = false
                },
                label = { Text("教えてもらったリンク") },
                isError = isUnreadable,
                supportingText = {
                    Text(if (isUnreadable) "レシピのリンクが見つかりません" else "文がいっしょに入っていても、そのまま貼れます")
                },
                maxLines = 5,
            )
        },
        confirmButton = {
            TextButton(onClick = {
                val link = parseSharedRecipeLink(text)

                if (link == null) {
                    isUnreadable = true
                } else {
                    onClose()
                    onOpen(link)
                }
            }) { Text("開く") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("やめる") } },
    )
}
