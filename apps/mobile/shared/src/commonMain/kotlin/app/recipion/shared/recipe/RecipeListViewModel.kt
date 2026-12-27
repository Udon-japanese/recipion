package app.recipion.shared.recipe

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.recipion.shared.api.FailureKind
import app.recipion.shared.api.failureKindOf
import app.recipion.shared.api.userMessageOf
import app.recipion.shared.config.recipeData
import app.recipion.shared.shopping.OwnerScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

val makeableFilterLabel: String get() = recipeData.listMessages.makeableFilter

data class RecipeListUiState(
    // 読み込めるまで null。
    val recipes: List<RecipeSummary>? = null,
    val query: String = "",
    val selectedTags: Set<RecipeTagFilter> = emptySet(),
    val isLoading: Boolean = false,
    val cachedAt: String? = null,
    val isOffline: Boolean = false,
    val errorMessage: String? = null,
    // 「在庫で作れる」の絞り込み。
    val isMakeableOnly: Boolean = false,
    // 在庫で作れるレシピ（公開 ID → 行に付ける印）。比べ終わるまで null。
    private val makeable: Map<String, String?>? = null,
    private val isCompareFailed: Boolean = false,
) {
    val tags: List<RecipeTagFilter> = collectOwnRecipeTags(recipes.orEmpty())

    // 在庫と比べ終わるまでは、作れないものを混ぜて見せないよう、空にする。
    val shown: List<RecipeSummary> = filterOwnRecipes(recipes.orEmpty(), query, selectedTags)
        .filter { !isMakeableOnly || makeable?.containsKey(it.publicId) == true }

    fun makeableLabel(recipe: RecipeSummary): String? = if (isMakeableOnly) makeable?.get(recipe.publicId) else null

    // 1件も見せるものがないときの文。
    val emptyMessage: String
        get() = with(recipeData.listMessages) {
            when {
                recipes.isNullOrEmpty() -> "レシピはまだありません。"
                isMakeableOnly && isCompareFailed -> compareFailed
                isMakeableOnly && makeable == null -> comparing
                query.isNotBlank() -> noQueryMatch.replace("{query}", query.trim())
                isMakeableOnly && selectedTags.isNotEmpty() -> noConditionMatch
                isMakeableOnly -> noMakeable
                else -> noTagMatch
            }
        }
}

class RecipeListViewModel(
    private val ownerScope: OwnerScope.User,
    private val repository: RecipeRepository,
) : ViewModel() {
    private val mutableState = MutableStateFlow(RecipeListUiState())

    val state: StateFlow<RecipeListUiState> = mutableState.asStateFlow()

    private var loading: Job? = null

    private var comparing: Job? = null

    fun setMakeableOnly(isOnly: Boolean) {
        mutableState.update { it.copy(isMakeableOnly = isOnly, makeable = null, isCompareFailed = false) }
        comparing?.cancel()
        if (isOnly) compareWithStock()
    }

    // 読み直しのときは、比べ終わるまで、前の結果を見せておく。
    private fun compareWithStock() {
        comparing?.cancel()
        comparing = viewModelScope.launch {
            try {
                val makeable = repository.makeableRecipes(ownerScope)

                mutableState.update { it.copy(makeable = makeable, isCompareFailed = false) }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                mutableState.update { it.copy(makeable = null, isCompareFailed = true) }
            }
        }
    }

    // 画面を開いたとき・アプリに戻ったとき・「更新」。
    fun refresh() {
        // 在庫は、ほかの画面で変わっていることがある。
        if (state.value.isMakeableOnly) compareWithStock()
        if (loading?.isActive == true) return

        mutableState.update { it.copy(isLoading = true, errorMessage = null) }
        loading = viewModelScope.launch {
            try {
                // 待っている間に見えるよう、先に端末の控えを出す。
                if (state.value.recipes == null) repository.cachedList(ownerScope)?.let { show(it.value) }

                val loaded = repository.loadList(ownerScope)

                show(loaded.value)
                mutableState.update { it.copy(cachedAt = loaded.cachedAt, isOffline = loaded.isOffline) }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                if (failureKindOf(error) == FailureKind.Account) mutableState.update { RecipeListUiState() }
                mutableState.update { it.copy(errorMessage = "レシピを読み込めませんでした。${userMessageOf(error)}") }
            } finally {
                mutableState.update { it.copy(isLoading = false) }
            }
        }
    }

    // もう使われていないタグは、絞り込みから外す。
    private fun show(recipes: List<RecipeSummary>) = mutableState.update { current ->
        val updated = current.copy(recipes = recipes)

        updated.copy(selectedTags = updated.selectedTags.intersect(updated.tags.toSet()))
    }

    fun search(query: String) = mutableState.update { it.copy(query = query.take(recipeData.search.maxQueryLength)) }

    fun toggleTag(tag: RecipeTagFilter) = mutableState.update {
        it.copy(selectedTags = if (tag in it.selectedTags) it.selectedTags - tag else it.selectedTags + tag)
    }
}
