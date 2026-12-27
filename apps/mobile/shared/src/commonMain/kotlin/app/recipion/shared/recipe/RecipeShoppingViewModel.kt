package app.recipion.shared.recipe

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.recipion.shared.api.gen.RecipeShoppingPlan
import app.recipion.shared.api.userMessageOf
import app.recipion.shared.inventory.InventoryRepository
import app.recipion.shared.inventory.availableRegistration
import app.recipion.shared.shopping.OwnerScope
import app.recipion.shared.shopping.ShoppingSyncer
import app.recipion.shared.shopping.randomRecordId
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

data class RecipeShoppingUiState(
    val plan: RecipeShoppingPlan? = null,
    val amountMode: AmountMode = AmountMode.USUAL,
    val duplicateMode: DuplicateMode = DuplicateMode.MAX,
    // 自分で変えたチェック（材料の ID → 入れるか）。
    val checks: Map<String, Boolean> = emptyMap(),
    // 「ある」「管理しない」を処理している材料。
    val busyId: String? = null,
    val isLoading: Boolean = false,
    // 入れ終えた件数。選び方を変えるまで残す。
    val appliedCount: Int? = null,
    val errorMessage: String? = null,
) {
    val rows: List<RecipeShoppingRow> = plan?.rowsFor(amountMode, duplicateMode, checks).orEmpty()

    val selectedCount: Int get() = rows.count { it.isChecked }

    // 入れ終えたあとは、選び方を変えるまで押せない（同じものを、もう一度入れない）。
    val canApply: Boolean get() = plan != null && !isLoading && busyId == null && appliedCount == null && selectedCount > 0
}

class RecipeShoppingViewModel(
    private val ownerScope: OwnerScope.User,
    private val publicId: String,
    private val recipes: RecipeRepository,
    private val inventory: InventoryRepository,
    private val syncer: ShoppingSyncer,
) : ViewModel() {
    private val mutableState = MutableStateFlow(RecipeShoppingUiState())

    val state: StateFlow<RecipeShoppingUiState> = mutableState.asStateFlow()

    private var wantedYield: Double? = null
    private var working: Job? = null

    // シートを開いたとき。前に開いたときの選び方は、残さない。
    fun open(wantedYield: Double?) {
        this.wantedYield = wantedYield
        mutableState.value = RecipeShoppingUiState()
        launchWork {
            mutableState.update { it.copy(amountMode = recipes.shoppingAmountMode()) }
            load()
        }
    }

    fun reload() = launchWork { load() }

    // 前の作業の途中で開き直したら、前の結果では上書きしない。
    private fun launchWork(work: suspend () -> Unit) {
        working?.cancel()
        working = viewModelScope.launch { work() }
    }

    private suspend fun load() {
        mutableState.update { it.copy(isLoading = true, errorMessage = null) }
        try {
            val request = recipeShoppingRequest(publicId, wantedYield, syncer.store.read(ownerScope))
            val plan = recipes.planShopping(ownerScope, request)

            mutableState.update { it.copy(plan = plan, isLoading = false) }
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            // 古い計画のまま入れると、メモにあるものを二重に足しうるので、残さない。
            mutableState.update {
                it.copy(plan = null, isLoading = false, errorMessage = "在庫と比べられませんでした。${userMessageOf(error)}")
            }
        }
    }

    fun chooseAmountMode(mode: AmountMode) {
        mutableState.update { it.copy(amountMode = mode, appliedCount = null) }
        viewModelScope.launch { recipes.rememberShoppingAmountMode(mode) }
    }

    fun chooseDuplicateMode(mode: DuplicateMode) = mutableState.update { it.copy(duplicateMode = mode, appliedCount = null) }

    fun check(rows: List<RecipeShoppingRow>, checked: Boolean) =
        mutableState.update { state ->
            state.copy(checks = state.checks + rows.filter { it.canCheck }.associate { it.id to checked }, appliedCount = null)
        }

    fun apply() {
        val current = state.value.takeIf { it.canApply } ?: return

        mutableState.update { it.copy(isLoading = true, errorMessage = null) }
        launchWork {
            try {
                syncer.store.update(ownerScope) { recipeShoppingChange(current.rows, it) }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                mutableState.update { it.copy(isLoading = false, errorMessage = "買い物メモに保存できませんでした。もう一度お試しください") }
                return@launchWork
            }

            mutableState.update { it.copy(checks = emptyMap(), appliedCount = current.selectedCount) }
            viewModelScope.launch { sync() }
            load()
        }
    }

    // 送れなくても、送る印が残り、買い物メモの画面で送り直す。
    private suspend fun sync() {
        try {
            syncer.sync(ownerScope)
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
        }
    }

    // 在庫に「ある」で登録する。
    fun registerAvailable(row: RecipeShoppingRow) = changeStock(row, "在庫に登録できませんでした。") {
        inventory.register(ownerScope, availableRegistration(row.name, transactionId = randomRecordId()))
    }

    // 在庫で管理しない材料にする。
    fun markUnmanaged(row: RecipeShoppingRow) = changeStock(row, "管理しない材料にできませんでした。") {
        recipes.markUnmanaged(ownerScope, row.name)
    }

    private fun changeStock(row: RecipeShoppingRow, failure: String, change: suspend () -> Unit) {
        val current = state.value

        if (current.busyId != null || current.isLoading) return

        mutableState.update { it.copy(busyId = row.id, errorMessage = null) }
        launchWork {
            try {
                change()
                load()
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                mutableState.update { it.copy(errorMessage = failure + userMessageOf(error)) }
            } finally {
                mutableState.update { it.copy(busyId = null) }
            }
        }
    }
}
