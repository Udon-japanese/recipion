package app.recipion.shared.recipe

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.recipion.shared.api.gen.RecipeCookChoice
import app.recipion.shared.api.gen.RecipeCookStats
import app.recipion.shared.api.userMessageOf
import app.recipion.shared.inventory.ConsumptionCorrection
import app.recipion.shared.inventory.ConsumptionUndo
import app.recipion.shared.inventory.InventoryRepository
import app.recipion.shared.inventory.MadeRecipeStocking
import app.recipion.shared.inventory.recipeConsumption
import app.recipion.shared.shopping.OwnerScope
import app.recipion.shared.shopping.randomRecordId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

data class RecipeCookUiState(
    // リンク先のレシピは、在庫のできあがりがあれば、それから使う。
    val usesMadeStock: Boolean = true,
    // できあがりも在庫に入れるか。null は、レシピの設定（作り置き）のまま。
    val putsInStock: Boolean? = null,
    val isWorking: Boolean = false,
    // 「つくった！」の結果（シートを出している間だけ）。
    val outcome: CookOutcome? = null,
    val correction: CookCorrection? = null,
    val stats: RecipeCookStats? = null,
    val errorMessage: String? = null,
)

class RecipeCookViewModel(
    private val ownerScope: OwnerScope.User,
    private val publicId: String,
    private val recipes: RecipeRepository,
    private val inventory: InventoryRepository,
    private val createId: () -> String = ::randomRecordId,
) : ViewModel() {
    private val mutableState = MutableStateFlow(RecipeCookUiState())

    val state: StateFlow<RecipeCookUiState> = mutableState.asStateFlow()

    // つくった回数。読めなければ、出さないだけ。
    fun refreshStats() {
        viewModelScope.launch {
            val stats = succeeded { recipes.cookStats(ownerScope, publicId) } ?: return@launch

            mutableState.update { it.copy(stats = stats) }
        }
    }

    fun setUsesMadeStock(uses: Boolean) = mutableState.update { it.copy(usesMadeStock = uses) }

    fun setPutsInStock(puts: Boolean) = mutableState.update { it.copy(putsInStock = puts) }

    fun cook(wantedYield: Double?, putsInStock: Boolean) {
        if (state.value.outcome != null) return

        work("在庫から引けませんでした。") {
            val plan = recipes.planCook(ownerScope, RecipeCookRequest(publicId, wantedYield, state.value.usesMadeStock))

            // 途中で失敗しても、引けた分を戻せるように、引く前から結果を持つ。
            mutableState.update { it.copy(outcome = plan.start(publicId, putsInStock, createId)) }
            finishRemaining()
        }
    }

    // まだ済んでいないもの（引く・在庫に入れる・記録）を進める。1つが失敗しても、残りは続ける。
    private suspend fun finishRemaining() {
        val outcome = state.value.outcome ?: return

        outcome.failed.forEach { deduct(outcome.sourceId, it) }

        outcome.production?.takeIf { !it.isDone }?.let { production ->
            succeeded {
                inventory.stockMadeRecipe(MadeRecipeStocking(publicId, production.transactionId, outcome.sourceId, production.batches))
            }?.let { updateOutcome { it.copy(production = production.copy(isDone = true)) } }
        }

        if (!outcome.isRecorded) {
            succeeded { recipes.recordCook(RecipeCookRecord(publicId, outcome.sourceId, outcome.yieldText)) to true }?.let { (stats) ->
                updateOutcome { it.copy(isRecorded = true) }
                mutableState.update { it.copy(stats = stats) }
            }
        }
    }

    private suspend fun deduct(sourceId: String, row: CookedRow) {
        succeeded {
            inventory.adjust(ownerScope, recipeConsumption(row.transactionId, row.item.id, row.quantity, row.item.stockUnitCode, sourceId))
        }?.let { updateOutcome { it.withRow(row.id) { current -> current.copy(isFailed = false) } } }
    }

    fun retry() = work { finishRemaining() }

    // 選ぶ材料を、選んだ引く先から引く。
    fun choose(choice: RecipeCookChoice, option: Int) = work {
        updateOutcome { it.choosing(choice, option, createId) }

        val outcome = state.value.outcome ?: return@work

        outcome.failed.find { it.id == choice.id }?.let { deduct(outcome.sourceId, it) }
    }

    fun undo() = work("元に戻せませんでした。") {
        val sourceId = state.value.outcome?.sourceId ?: return@work
        val unreturned = inventory.undoConsumption(ownerScope, ConsumptionUndo(sourceId))
        val stats = recipes.cancelCook(publicId, sourceId)

        updateOutcome { it.undone(unreturned) }
        mutableState.update { it.copy(stats = stats, correction = null) }
    }

    fun returnRow(row: CookedRow) = work("${row.name}を戻せませんでした。") {
        val sourceId = state.value.outcome?.sourceId ?: return@work

        inventory.undoConsumption(ownerScope, ConsumptionUndo(sourceId, listOf(row.item.id)))
        updateOutcome { it.returned(listOf(row.item.id)) }
        mutableState.update { it.copy(correction = null) }
    }

    fun startCorrection(row: CookedRow) = mutableState.update { it.copy(correction = CookCorrection(row)) }

    fun changeCorrection(change: (CookCorrection) -> CookCorrection) =
        mutableState.update { it.copy(correction = it.correction?.let(change)) }

    fun cancelCorrection() = mutableState.update { it.copy(correction = null) }

    fun submitCorrection() {
        val correction = state.value.correction ?: return
        val problem = correction.problem()
        val quantity = correction.quantity()

        if (problem != null || quantity == null) return changeCorrection { it.copy(errorMessage = problem) }
        if (correction.isUnchanged) return cancelCorrection()

        work("${correction.row.name}の量を直せませんでした。") {
            val sourceId = state.value.outcome?.sourceId ?: return@work
            val consumed = inventory.correctConsumption(ownerScope, ConsumptionCorrection(createId(), sourceId, correction.row.item.id, quantity))

            updateOutcome { it.withRow(correction.rowId) { row -> row.corrected(consumed) } }
            cancelCorrection()
        }
    }

    // 作業中は、結果を見失わないように、閉じない。
    fun close() = mutableState.update { if (it.isWorking) it else it.copy(outcome = null, correction = null, errorMessage = null) }

    private fun updateOutcome(change: (CookOutcome) -> CookOutcome) = mutableState.update { it.copy(outcome = it.outcome?.let(change)) }

    // 1つずつ行う。failure は、できなかったときの文の前半。
    private fun work(failure: String = "", action: suspend () -> Unit) {
        if (state.value.isWorking) return

        mutableState.update { it.copy(isWorking = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                action()
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                mutableState.update { it.copy(errorMessage = failure + userMessageOf(error)) }
            } finally {
                mutableState.update { it.copy(isWorking = false) }
            }
        }
    }

    // できなければ null。
    private suspend fun <T : Any> succeeded(action: suspend () -> T?): T? =
        try {
            action()
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            null
        }
}
