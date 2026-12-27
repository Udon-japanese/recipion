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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.cancellation.CancellationException

data class RecipeDetailUiState(
    val view: RecipeView? = null,
    // 材料のリンク先のレシピ（公開 ID → レシピ）。
    val linkedRecipes: Map<String, Recipe> = emptyMap(),
    // 削除されたか、見られないレシピ。
    val isMissing: Boolean = false,
    val isLoading: Boolean = false,
    val cachedAt: String? = null,
    val isOffline: Boolean = false,
    val errorMessage: String? = null,
    val householdSize: Double? = null,
    // 自分で選んだ、できあがりの数。
    val chosenYield: Double? = null,
    val keepsScreenOn: Boolean = false,
) {
    // 量を変える操作。変えられないレシピ・数のない量（作りやすい分量）では null。
    val yieldControl: YieldControl? = view?.recipe?.takeIf { it.scalable }?.let { recipe ->
        parseRecipeYield(recipe.yieldText)?.let {
            YieldControl(it, resolveWantedYield(recipe.yieldText, recipe.scalable, chosenYield, householdSize) ?: it.quantity)
        }
    }

    // 分量に掛ける割合。
    private val ratio: Double get() = yieldControl?.ratio ?: 1.0

    val ingredients: RecipeIngredientList? = view?.recipe?.let { RecipeIngredientList(it, ratio, linkedRecipes) }
}

class RecipeDetailViewModel(
    private val ownerScope: OwnerScope.User,
    private val publicId: String,
    private val repository: RecipeRepository,
    // 開いたときに見せる、できあがりの数（材料のリンクから開いたときの、要る量）。
    initialYield: Double? = null,
) : ViewModel() {
    private val mutableState = MutableStateFlow(RecipeDetailUiState(chosenYield = initialYield))

    val state: StateFlow<RecipeDetailUiState> = mutableState.asStateFlow()

    private var loading: Job? = null

    // 画面を開いたとき・アプリに戻ったとき・「もう一度」。
    fun refresh() {
        if (loading?.isActive == true) return

        mutableState.update { it.copy(isLoading = true, errorMessage = null) }
        loading = viewModelScope.launch {
            try {
                if (state.value.view == null) {
                    val householdSize = repository.cachedHouseholdSize(ownerScope)?.value
                    val keepsScreenOn = repository.keepsScreenOn()

                    mutableState.update { it.copy(householdSize = householdSize, keepsScreenOn = keepsScreenOn) }
                    repository.cachedRecipe(ownerScope, publicId)?.let { cached ->
                        val linkedRecipes = cached.value?.let { repository.cachedLinkedRecipes(ownerScope, it.recipe) }.orEmpty()

                        mutableState.update { it.copy(view = cached.value, linkedRecipes = linkedRecipes) }
                    }
                }

                val householdSize = loadHouseholdSize()
                val loaded = repository.loadRecipe(ownerScope, publicId)
                val linkedRecipes = loaded.value?.let { repository.loadLinkedRecipes(ownerScope, it.recipe) }.orEmpty()

                mutableState.update {
                    it.copy(
                        view = loaded.value,
                        linkedRecipes = linkedRecipes,
                        householdSize = householdSize,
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

    // 読めなくても、レシピは出す（今の人数のまま）。ログインの問題は、レシピの読み込みで伝える。
    private suspend fun loadHouseholdSize(): Double? =
        try {
            repository.householdSize(ownerScope).value
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            state.value.householdSize
        }

    fun chooseYield(quantity: Double) = mutableState.update { it.copy(chosenYield = quantity) }

    // 読めない数は、変えない。
    fun typeYield(text: String) {
        parseWantedYieldInput(text)?.let(::chooseYield)
    }

    // うちの人数ではなく、レシピの量に戻す。
    fun resetYield() = mutableState.update { it.copy(chosenYield = it.yieldControl?.recipeYield?.quantity) }

    private val savingSettings = Mutex()

    // 続けて切り替えても、あとの設定が残るよう、順に書く。
    fun setKeepsScreenOn(keepsOn: Boolean) {
        mutableState.update { it.copy(keepsScreenOn = keepsOn) }
        viewModelScope.launch { savingSettings.withLock { repository.rememberKeepsScreenOn(state.value.keepsScreenOn) } }
    }
}
