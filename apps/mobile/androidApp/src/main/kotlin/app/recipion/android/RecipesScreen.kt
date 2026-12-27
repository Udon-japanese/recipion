package app.recipion.android

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.recipion.shared.recipe.PublicRecipesViewModel
import app.recipion.shared.recipe.RecipeCookLogViewModel
import app.recipion.shared.recipe.RecipeCookViewModel
import app.recipion.shared.recipe.RecipeDetailViewModel
import app.recipion.shared.recipe.RecipeListUiState
import app.recipion.shared.recipe.RecipeEditorKind
import app.recipion.shared.recipe.RecipeEditorViewModel
import app.recipion.shared.recipe.RecipeLinkLookupViewModel
import app.recipion.shared.recipe.RecipeLinkTarget
import app.recipion.shared.recipe.RecipeListViewModel
import app.recipion.shared.recipe.RecipeOwnerViewModel
import app.recipion.shared.recipe.RecipeParentChangesViewModel
import app.recipion.shared.recipe.RecipeShoppingViewModel
import app.recipion.shared.recipe.RecipeSummary
import app.recipion.shared.recipe.RecipeTagFilter
import app.recipion.shared.recipe.RecipeVisibility
import app.recipion.shared.recipe.label
import app.recipion.shared.recipe.makeableFilterLabel
import app.recipion.shared.report.ReportViewModel
import app.recipion.shared.shopping.OwnerScope
import java.io.Serializable

// wantedYield は、材料のリンクから開いたときの、要る量（できあがりの数）。passphrase は、限定公開の共有のリンクに入っていたもの。
private data class OpenedRecipe(val publicId: String, val wantedYield: Double? = null, val passphrase: String? = null) : Serializable

// 開いているエディタ。もとのレシピの変更を取り込むときは、先に比べる画面（isComparing）を出す。
private data class OpenedEditor(
    val kind: RecipeEditorKind,
    val recipeId: String = "",
    val isComparing: Boolean = false,
    val isChangedAgain: Boolean = false,
    val openedAt: Long = 0,
) : Serializable {
    companion object {
        fun compare(recipeId: String, isChangedAgain: Boolean = false) =
            OpenedEditor(RecipeEditorKind.Merge, recipeId, isComparing = true, isChangedAgain, System.currentTimeMillis())
    }
}

private enum class RecipeSource(val label: String) {
    Mine("自分のレシピ"),
    Public("みんなのレシピ"),
}

// 一覧と、その上に重ねて開いたレシピ（本文のリンクから、別のレシピへ続けて開ける）。
@Composable
fun RecipesTab(
    ownerScope: OwnerScope.User,
    dependencies: AppDependencies,
    onOpenShopping: () -> Unit,
    account: @Composable () -> Unit,
) {
    val repository = dependencies.recipeRepository
    var opened by rememberSaveable { mutableStateOf(emptyList<OpenedRecipe>()) }
    // レシピを見て戻っても、一覧の位置を保つ。
    val listState = rememberLazyListState()
    var editing by rememberSaveable { mutableStateOf<OpenedEditor?>(null) }
    var showsCookLog by rememberSaveable { mutableStateOf(false) }
    val cookLogState = rememberLazyListState()
    var source by rememberSaveable { mutableStateOf(RecipeSource.Mine) }
    val publicListState = rememberLazyListState()
    val own = viewModel(key = "recipes:${ownerScope.key}") { RecipeListViewModel(ownerScope, repository) }
    val public = viewModel(key = "public-recipes:${ownerScope.key}") { PublicRecipesViewModel(repository) }
    // リンク先を見て戻っても、下のレシピのチェックと位置を保つ。
    val screens = rememberSaveableStateHolder()
    val current = opened.lastOrNull()

    editing?.let { target ->
        val ownList by own.state.collectAsStateWithLifecycle()

        // エディタを開いたままアプリが終わっていたら、一覧をまだ読んでいない。
        LaunchedEffect(own) { if (own.state.value.recipes == null) own.refresh() }

        if (target.isComparing) {
            RecipeParentChangesScreen(
                // 開くたびに、いまの内容で比べ直す。
                viewModel(key = "recipe-parent-changes:${ownerScope.key}:${target.recipeId}:${target.openedAt}") {
                    RecipeParentChangesViewModel(ownerScope, target.recipeId, repository)
                },
                isChangedAgain = target.isChangedAgain,
                onOpenEditor = { editing = OpenedEditor(RecipeEditorKind.Merge, target.recipeId) },
                onClose = { editing = null },
            )
        } else {
            RecipeEditorScreen(
                viewModel(key = "recipe-editor:${ownerScope.key}:${target.kind}:${target.recipeId}") {
                    RecipeEditorViewModel(ownerScope, target.kind, target.recipeId, repository)
                },
                kind = target.kind,
                linkLookup = viewModel(key = "recipe-link-lookup:${ownerScope.key}") { RecipeLinkLookupViewModel(repository) },
                // 書いているレシピ自身には、リンクできない。
                linkTargets = ownList.recipes.orEmpty()
                    .filter { target.kind == RecipeEditorKind.Fork || it.publicId != target.recipeId }
                    .map { RecipeLinkTarget(it.publicId, it.name, it.createdAt) },
                personalTagSuggestions = ownList.tags.filterIsInstance<RecipeTagFilter.Personal>().map { it.label },
                onClose = { editing = null },
                onSaved = {
                    editing = null
                    when (target.kind) {
                        RecipeEditorKind.New -> opened = listOf(OpenedRecipe(it))
                        RecipeEditorKind.Fork -> opened = opened + OpenedRecipe(it)
                        RecipeEditorKind.Edit, RecipeEditorKind.Merge -> Unit
                    }
                },
                onParentChanged = { editing = OpenedEditor.compare(target.recipeId, isChangedAgain = true) },
            )
        }
        return
    }

    if (current == null && showsCookLog) {
        BackHandler { showsCookLog = false }
        RecipeCookLogScreen(
            viewModel(key = "recipe-cooks:${ownerScope.key}") { RecipeCookLogViewModel(ownerScope, repository) },
            cookLogState,
            onOpen = { opened = listOf(OpenedRecipe(it)) },
            onBack = { showsCookLog = false },
        )
    } else if (current == null) {
        Column(modifier = Modifier.fillMaxSize()) {
            ScreenHeader("レシピ") {
                TextButton(onClick = if (source == RecipeSource.Mine) own::refresh else public::reload) { Text("更新") }
                account()
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                RecipeSource.entries.forEachIndexed { index, entry ->
                    SegmentedButton(
                        selected = source == entry,
                        onClick = { source = entry },
                        shape = SegmentedButtonDefaults.itemShape(index, RecipeSource.entries.size),
                        label = { Text(entry.label) },
                    )
                }
            }

            when (source) {
                RecipeSource.Mine -> OwnRecipes(
                    own,
                    listState,
                    onOpen = { opened = listOf(OpenedRecipe(it)) },
                    onCreate = { editing = OpenedEditor(RecipeEditorKind.New) },
                    onOpenCookLog = { showsCookLog = true },
                )
                RecipeSource.Public -> PublicRecipes(
                    public,
                    publicListState,
                    onOpen = { opened = listOf(OpenedRecipe(it)) },
                    onOpenLink = { opened = listOf(OpenedRecipe(it.publicId, passphrase = it.passphrase)) },
                )
            }
        }
    } else {
        val screenKey = "${opened.size}:${current.publicId}"

        fun goBack() {
            opened = opened.dropLast(1)
            screens.removeState(screenKey)
        }

        BackHandler(onBack = ::goBack)
        screens.SaveableStateProvider(screenKey) {
            RecipeDetailScreen(
                viewModel(key = "recipe:${ownerScope.key}:${current.publicId}:${current.wantedYield}:${current.passphrase}") {
                    RecipeDetailViewModel(ownerScope, current.publicId, repository, current.wantedYield, current.passphrase)
                },
                viewModel(key = "recipe-shopping:${ownerScope.key}:${current.publicId}") {
                    RecipeShoppingViewModel(ownerScope, current.publicId, repository, dependencies.inventoryRepository, dependencies.shoppingSyncer)
                },
                viewModel(key = "recipe-cook:${ownerScope.key}:${current.publicId}") {
                    RecipeCookViewModel(ownerScope, current.publicId, repository, dependencies.inventoryRepository)
                },
                viewModel(key = "report:${ownerScope.key}") { ReportViewModel(dependencies.reports) },
                viewModel(key = "recipe-owner:${ownerScope.key}:${current.publicId}") { RecipeOwnerViewModel(ownerScope, current.publicId, repository) },
                onOpenShopping = onOpenShopping,
                onOpen = { publicId, wantedYield ->
                    if (publicId != current.publicId) opened = opened + OpenedRecipe(publicId, wantedYield)
                },
                onEdit = { editing = OpenedEditor(RecipeEditorKind.Edit, current.publicId) },
                onFork = { editing = OpenedEditor(RecipeEditorKind.Fork, current.publicId) },
                onCompareWithParent = { editing = OpenedEditor.compare(current.publicId) },
                onBack = ::goBack,
            )
        }
    }
}

@Composable
private fun OwnRecipes(
    viewModel: RecipeListViewModel,
    listState: LazyListState,
    onOpen: (publicId: String) -> Unit,
    onCreate: () -> Unit,
    onOpenCookLog: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose {}
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (state.isLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

        HeldTextField(
            state.query,
            viewModel::search,
            label = "自分のレシピを探す",
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )

        if (state.tags.isNotEmpty()) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.tags.forEach { tag ->
                    FilterChip(
                        selected = tag in state.selectedTags,
                        onClick = { viewModel.toggleTag(tag) },
                        label = { Text(tag.label) },
                    )
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            FilterChip(
                selected = state.isMakeableOnly,
                onClick = { viewModel.setMakeableOnly(!state.isMakeableOnly) },
                label = { Text(makeableFilterLabel) },
            )
            Row {
                TextButton(onClick = onOpenCookLog) { Text("つくった記録") }
                TextButton(onClick = onCreate) { Text("登録") }
            }
        }

        state.cachedAt?.let { CachedNotice("レシピ", it, state.isOffline) }

        state.errorMessage?.let {
            Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
        }

        RecipeRows(state, listState, onOpen)
    }
}

@Composable
private fun RecipeRows(state: RecipeListUiState, listState: LazyListState, onOpen: (publicId: String) -> Unit) {
    if (state.recipes == null) return

    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
        items(state.shown, key = { it.publicId }) { recipe ->
            RecipeRow(recipe, state.makeableLabel(recipe), onOpen = { onOpen(recipe.publicId) })
            HorizontalDivider()
        }

        if (state.shown.isEmpty()) {
            item(key = "empty") {
                Text(
                    state.emptyMessage,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    }
}

@Composable
private fun RecipeRow(recipe: RecipeSummary, makeableLabel: String?, onOpen: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(recipe.name)
        Text(
            listOfNotNull(
                recipe.yieldText.ifEmpty { null },
                recipe.visibility.takeIf { it != RecipeVisibility.Private }?.label,
                makeableLabel,
            ).joinToString("・"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
