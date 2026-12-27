package app.recipion.shared.recipe

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.recipion.shared.api.FailureKind
import app.recipion.shared.api.failureKindOf
import app.recipion.shared.api.userMessageOf
import app.recipion.shared.shopping.OwnerScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

data class RecipeDetailUiState(
    val view: RecipeView? = null,
    // 削除されたか、見られないレシピ。
    val isMissing: Boolean = false,
    val isLoading: Boolean = false,
    val cachedAt: String? = null,
    val isOffline: Boolean = false,
    val errorMessage: String? = null,
)

class RecipeDetailViewModel(
    private val ownerScope: OwnerScope.User,
    private val publicId: String,
    private val repository: RecipeRepository,
) : ViewModel() {
    private val mutableState = MutableStateFlow(RecipeDetailUiState())

    val state: StateFlow<RecipeDetailUiState> = mutableState.asStateFlow()

    private var loading: Job? = null

    // 画面を開いたとき・アプリに戻ったとき・「もう一度」。
    fun refresh() {
        if (loading?.isActive == true) return

        mutableState.update { it.copy(isLoading = true, errorMessage = null) }
        loading = viewModelScope.launch {
            try {
                if (state.value.view == null) {
                    repository.cachedRecipe(ownerScope, publicId)?.let { cached ->
                        mutableState.update { it.copy(view = cached.value) }
                    }
                }

                val loaded = repository.loadRecipe(ownerScope, publicId)

                mutableState.update {
                    it.copy(
                        view = loaded.value,
                        isMissing = loaded.value == null,
                        cachedAt = loaded.cachedAt,
                        isOffline = loaded.isOffline,
                    )
                }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                if (failureKindOf(error) == FailureKind.Account) mutableState.update { RecipeDetailUiState() }
                mutableState.update { it.copy(errorMessage = "レシピを読み込めませんでした。${userMessageOf(error)}") }
            } finally {
                mutableState.update { it.copy(isLoading = false) }
            }
        }
    }
}
