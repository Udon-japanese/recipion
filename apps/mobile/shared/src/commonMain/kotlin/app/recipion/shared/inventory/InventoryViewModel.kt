package app.recipion.shared.inventory

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.recipion.shared.api.FailureKind
import app.recipion.shared.api.failureKindOf
import app.recipion.shared.api.userMessageOf
import app.recipion.shared.shopping.OwnerScope
import app.recipion.shared.shopping.isoTimestampNow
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
)

class InventoryViewModel(
    private val ownerScope: OwnerScope.User,
    private val loader: InventoryListLoader,
    private val purchases: InventoryPurchaseSyncer,
    // カタログの読み込みと並べ替えは、画面のスレッドの外で行う。
    private val computation: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val mutableState = MutableStateFlow(InventoryUiState())

    val state: StateFlow<InventoryUiState> = mutableState.asStateFlow()

    private var items: List<InventoryItem>? = null
    private var loading: Job? = null
    private var arranging: Job? = null

    // 画面を開いたとき・アプリに戻ったとき・「更新」。
    fun refresh() {
        if (loading?.isActive == true) return

        mutableState.update { it.copy(isLoading = true, errorMessage = null) }
        loading = viewModelScope.launch {
            try {
                // 待っている間に見えるよう、先に端末の控えを出す。
                if (items == null) loader.cached(ownerScope)?.let { show(it.items) }

                // まだ送っていない購入があれば、先に在庫へ入れる（結果は、買い物メモの画面で伝える）。
                purchases.sync(ownerScope)
                val loaded = loader.load(ownerScope)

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
        arrange()
    }

    fun search(query: String) = change { it.copy(query = query) }

    fun groupBy(by: InventoryGroupBy) = change { it.copy(by = by) }

    fun setHideOutOfStock(hide: Boolean) = change { it.copy(hideOutOfStock = hide) }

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
