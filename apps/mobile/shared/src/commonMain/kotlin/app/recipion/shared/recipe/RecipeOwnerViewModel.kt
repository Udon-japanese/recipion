package app.recipion.shared.recipe

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.recipion.shared.api.userMessageOf
import app.recipion.shared.config.recipeData
import app.recipion.shared.shopping.OwnerScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlin.coroutines.cancellation.CancellationException

@Serializable
data class RecipeOwnerMessages(val delete: Delete, val passphrase: Passphrase) {
    @Serializable
    data class Delete(val title: String, val body: String, val confirm: String, val failed: String)

    @Serializable
    data class Passphrase(
        val note: String,
        val regenerateTitle: String,
        val regenerateBody: String,
        val regenerated: String,
        val regenerateFailed: String,
    )
}

val recipeOwnerMessages: RecipeOwnerMessages get() = recipeData.ownerMessages

data class RecipeOwnerUiState(
    // 限定公開のパスフレーズ。読み込めるまでと、限定公開でなければ null。
    val passphrase: String? = null,
    val isWorking: Boolean = false,
    val message: String? = null,
    val errorMessage: String? = null,
    val isDeleted: Boolean = false,
)

// 自分のレシピの操作（削除・パスフレーズ）。
class RecipeOwnerViewModel(
    private val ownerScope: OwnerScope.User,
    private val publicId: String,
    private val repository: RecipeRepository,
) : ViewModel() {
    private val mutableState = MutableStateFlow(RecipeOwnerUiState())

    val state: StateFlow<RecipeOwnerUiState> = mutableState.asStateFlow()

    // 限定公開のレシピを開いたとき。
    fun loadPassphrase() = work({ "パスフレーズを読み込めませんでした。${userMessageOf(it)}" }) {
        val passphrase = repository.passphrase(publicId)

        mutableState.update { it.copy(passphrase = passphrase) }
    }

    fun regeneratePassphrase() = work({ recipeOwnerMessages.passphrase.regenerateFailed }) {
        val passphrase = repository.regeneratePassphrase(publicId)

        mutableState.update { it.copy(passphrase = passphrase, message = recipeOwnerMessages.passphrase.regenerated) }
    }

    fun delete() = work({ "${recipeOwnerMessages.delete.failed}。${userMessageOf(it)}" }) {
        repository.deleteRecipe(ownerScope, publicId)
        mutableState.update { it.copy(isDeleted = true) }
    }

    private fun work(describeFailure: (Throwable) -> String, block: suspend () -> Unit) {
        if (state.value.isWorking || state.value.isDeleted) return

        mutableState.update { it.copy(isWorking = true, message = null, errorMessage = null) }
        viewModelScope.launch {
            try {
                block()
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                mutableState.update { it.copy(errorMessage = describeFailure(error)) }
            } finally {
                mutableState.update { it.copy(isWorking = false) }
            }
        }
    }
}
