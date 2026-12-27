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

data class RecipeListUiState(
    // 読み込めるまで null。
    val recipes: List<RecipeSummary>? = null,
    val query: String = "",
    val selectedTags: Set<RecipeTagFilter> = emptySet(),
    val isLoading: Boolean = false,
    val cachedAt: String? = null,
    val isOffline: Boolean = false,
    val errorMessage: String? = null,
) {
    val tags: List<RecipeTagFilter> = collectOwnRecipeTags(recipes.orEmpty())

    val shown: List<RecipeSummary> = filterOwnRecipes(recipes.orEmpty(), query, selectedTags)
}

class RecipeListViewModel(
    private val ownerScope: OwnerScope.User,
    private val repository: RecipeRepository,
) : ViewModel() {
    private val mutableState = MutableStateFlow(RecipeListUiState())

    val state: StateFlow<RecipeListUiState> = mutableState.asStateFlow()

    private var loading: Job? = null

    // 画面を開いたとき・アプリに戻ったとき・「更新」。
    fun refresh() {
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
