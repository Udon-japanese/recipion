package app.recipion.shared.inventory

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.recipion.shared.api.FailureKind
import app.recipion.shared.api.failureKindOf
import app.recipion.shared.api.userMessageOf
import app.recipion.shared.quantity.addToQuantityInput
import app.recipion.shared.quantity.initialQuantityInput
import app.recipion.shared.shopping.OwnerScope
import app.recipion.shared.shopping.isoTimestampNow
import app.recipion.shared.shopping.randomRecordId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

data class InventoryUiState(
    val by: InventoryGroupBy = InventoryGroupBy.Zone,
    val query: String = "",
    val hideOutOfStock: Boolean = false,
    val arrangement: InventoryArrangement = InventoryArrangement(),
    // 在庫の食材の数（絞り込む前）。null は、まだ読めていない。
    val itemCount: Int? = null,
    val isLoading: Boolean = false,
    // 端末の控えを出しているときの、控えた日時（ISO 8601）と、その理由。
    val cachedAt: String? = null,
    val isOffline: Boolean = false,
    val errorMessage: String? = null,
    // 開いている食材のパネル。
    val panel: InventoryPanel? = null,
) {
    // 控えを出している間は、増減できない（通信できるときだけ書く）。
    val isReadOnly: Boolean get() = cachedAt != null
}

class InventoryViewModel(
    private val ownerScope: OwnerScope.User,
    private val repository: InventoryRepository,
    private val purchases: InventoryPurchaseSyncer,
    // カタログの読み込みと並べ替えは、画面のスレッドの外で行う。
    private val computation: CoroutineDispatcher = Dispatchers.Default,
    private val createId: () -> String = ::randomRecordId,
) : ViewModel() {
    private val mutableState = MutableStateFlow(InventoryUiState())

    val state: StateFlow<InventoryUiState> = mutableState.asStateFlow()

    private var items: List<InventoryItem>? = null
    private var loading: Job? = null
    private var arranging: Job? = null

    // 届いたか分からない増減。同じ内容で押し直したら、同じ取引 ID で送る（二重に減らさない）。
    private var unconfirmed: InventoryAdjustment? = null

    // 画面を開いたとき・アプリに戻ったとき・「更新」。
    fun refresh() {
        if (loading?.isActive == true) return

        mutableState.update { it.copy(isLoading = true, errorMessage = null) }
        loading = viewModelScope.launch {
            try {
                // 待っている間に見えるよう、先に端末の控えを出す。
                if (items == null) repository.cached(ownerScope)?.let { show(it.items) }

                // まだ送っていない購入があれば、先に在庫へ入れる（結果は、買い物メモの画面で伝える）。
                purchases.sync(ownerScope)
                val loaded = repository.load(ownerScope)

                // 読み直した量を見て押すのは、新しい操作。
                if (loaded.cachedAt == null) unconfirmed = null
                show(loaded.items)
                mutableState.update { it.copy(cachedAt = loaded.cachedAt, isOffline = loaded.isOffline) }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                if (failureKindOf(error) == FailureKind.Account) show(emptyList())
                mutableState.update { it.copy(errorMessage = "在庫を読み込めませんでした。${userMessageOf(error)}") }
            } finally {
                mutableState.update { it.copy(isLoading = false) }
            }
        }
    }

    private fun show(loaded: List<InventoryItem>) {
        items = loaded
        mutableState.update { current ->
            val panel = current.panel ?: return@update current

            current.copy(panel = loaded.find { it.id == panel.item.id }?.let { panel.copy(item = it) })
        }
        arrange()
    }

    fun search(query: String) = change { it.copy(query = query) }

    fun groupBy(by: InventoryGroupBy) = change { it.copy(by = by) }

    fun setHideOutOfStock(hide: Boolean) = change { it.copy(hideOutOfStock = hide) }

    fun openPanel(itemId: String) {
        val item = items?.find { it.id == itemId } ?: return

        mutableState.update { it.copy(panel = InventoryPanel(item)) }
    }

    fun closePanel() = mutableState.update { it.copy(panel = null) }

    fun changePanelQuantity(text: String) = changePanel { it.copy(quantityText = text, errorMessage = null) }

    fun addToPanelQuantity(amount: Double) =
        changePanel { it.copy(quantityText = addToQuantityInput(it.quantityText, amount), errorMessage = null) }

    // 打った数はそのままで、単位だけを替える。
    fun togglePanelUnit() = changePanel { it.copy(unitLabel = it.toggledUnitLabel ?: it.unitLabel) }

    private fun changePanel(transform: (InventoryPanel) -> InventoryPanel) =
        mutableState.update { it.copy(panel = it.panel?.let(transform)) }

    // 「使った」「買い足した」、有無だけの食材の「なくなった」「ある」。
    fun adjust(operation: InventoryOperation) {
        val panel = state.value.panel ?: return

        if (panel.running != null || state.value.isReadOnly) return

        val quantity = when (val input = panel.stockQuantity()) {
            is StockQuantityInput.Invalid -> return changePanel { it.copy(errorMessage = input.message) }
            is StockQuantityInput.Valid -> input.quantity
        }
        val created = InventoryAdjustment(createId(), panel.item.id, quantity, panel.item.stockUnitCode, operation)
        val adjustment = unconfirmed?.takeIf { created.copy(transactionId = it.transactionId) == it } ?: created

        changePanel { it.copy(running = operation, errorMessage = null) }
        viewModelScope.launch {
            try {
                val adjusted = repository.adjust(ownerScope, adjustment)

                unconfirmed = null
                show(adjusted)
                changePanel { it.copy(quantityText = initialQuantityInput(it.unitLabel)) }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error

                val kind = failureKindOf(error)

                unconfirmed = adjustment.takeIf { kind == FailureKind.Offline || kind == FailureKind.Server }
                changePanel { it.copy(errorMessage = "在庫数量を変更できませんでした。${userMessageOf(error)}") }
            } finally {
                changePanel { it.copy(running = null) }
            }
        }
    }

    private fun change(transform: (InventoryUiState) -> InventoryUiState) {
        mutableState.update(transform)
        arrange()
    }

    private fun arrange() {
        val items = items ?: return
        val current = state.value

        arranging?.cancel()
        arranging = viewModelScope.launch {
            val arrangement = withContext(computation) {
                arrangeInventory(items, current.by, current.query, current.hideOutOfStock, today = japanDateOf(isoTimestampNow()))
            }

            mutableState.update { it.copy(arrangement = arrangement, itemCount = items.size) }
        }
    }
}
