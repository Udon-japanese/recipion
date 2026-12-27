package app.recipion.shared.inventory

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.recipion.shared.api.FailureKind
import app.recipion.shared.api.failureKindOf
import app.recipion.shared.api.userMessageOf
import app.recipion.shared.quantity.QuantityPreset
import app.recipion.shared.quantity.addToQuantityInput
import app.recipion.shared.quantity.initialQuantityInput
import app.recipion.shared.shopping.OwnerScope
import app.recipion.shared.shopping.randomRecordId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

data class InventoryUiState(
    val settings: InventoryListSettings = InventoryListSettings(),
    val query: String = "",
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
    val registration: InventoryRegistrationSheet = InventoryRegistrationSheet(),
) {
    // 控えを出している間は、増減できない（通信できるときだけ書く）。
    val isReadOnly: Boolean get() = cachedAt != null

    // 在庫にある食材の単位に合わせるため、一覧を読めてから追加する。
    val canRegister: Boolean get() = itemCount != null && !isReadOnly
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
    private val savingSettings = Mutex()

    // 場所の中での並び。読み込んだとき・期限などを直したときに、決め直す（null）。
    private var ranks: Map<String, Int>? = null

    // 操作を送っている食材。
    private val running = mutableSetOf<String>()

    // 食材ごとの、届いたか分からない増減。同じ内容で押し直したら、同じ取引 ID で送る（二重に減らさない）。
    private val unconfirmed = mutableMapOf<String, InventoryAdjustment>()

    // 届いたか分からない追加。同じ内容で押し直したら、同じ取引 ID で送る（二重に足さない）。
    private var unconfirmedRegistration: InventoryRegistration? = null
    private var preferring: Job? = null

    // 画面を開いたとき・アプリに戻ったとき・「更新」。
    fun refresh() {
        if (loading?.isActive == true) return

        mutableState.update { it.copy(isLoading = true, errorMessage = null) }
        loading = viewModelScope.launch {
            try {
                // 待っている間に見えるよう、先に端末の控えを出す。
                if (items == null) {
                    mutableState.update { it.copy(settings = repository.listSettings()) }
                    repository.cached(ownerScope)?.let { show(it.value) }
                }

                // まだ送っていない購入があれば、先に在庫へ入れる（結果は、買い物メモの画面で伝える）。
                purchases.sync(ownerScope)
                val loaded = repository.load(ownerScope)

                // 読み直した量を見て押すのは、新しい操作。
                if (loaded.cachedAt == null) {
                    unconfirmed.clear()
                    if (!state.value.registration.isOpen) unconfirmedRegistration = null
                }
                show(loaded.value)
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

    private fun show(loaded: List<InventoryItem>, keepsOrder: Boolean = false) {
        items = loaded
        if (!keepsOrder) ranks = null
        mutableState.update { current ->
            val registration = current.registration

            current.copy(
                panel = current.panel?.let { panel -> loaded.find { it.id == panel.item.id }?.let(panel::withItem) },
                registration = registration.copy(draft = registration.draft.withExisting(loaded)),
            )
        }
        arrange()
    }

    fun search(query: String) = change { it.copy(query = query) }

    fun groupBy(by: InventoryGroupBy) = changeSettings { it.copy(by = by) }

    fun setHideOutOfStock(hide: Boolean) = changeSettings { it.copy(hideOutOfStock = hide) }

    private fun changeSettings(transform: (InventoryListSettings) -> InventoryListSettings) {
        change { it.copy(settings = transform(it.settings)) }
        // 続けて変えても、古い設定が後から書かれないように、1つずつ、その時点の設定を書く。
        viewModelScope.launch { savingSettings.withLock { repository.rememberListSettings(state.value.settings) } }
    }

    fun openPanel(itemId: String) {
        val ingredientName = items?.find { it.id == itemId }?.name ?: return

        viewModelScope.launch {
            val memory = repository.amountMemory(ownerScope, ingredientName)
            val item = items?.find { it.id == itemId } ?: return@launch

            mutableState.update { it.copy(panel = InventoryPanel(item, memory, isRunning = itemId in running)) }
        }
    }

    // 開いている間は残していた、量のなくなった食材を、かくす。
    fun closePanel() = change { it.copy(panel = null) }

    fun changePanelQuantity(text: String) = changePanel { it.copy(quantityText = text, errorMessage = null) }

    fun chooseFixedPreset(preset: QuantityPreset) = changePanel { it.withFixedPreset(preset) }

    fun addToPanelQuantity(amount: Double) =
        changePanel { it.copy(quantityText = addToQuantityInput(it.quantityText, amount), errorMessage = null) }

    // 在庫の単位と、ロットの換算の単位から選ぶ。
    fun choosePanelUnit(option: String) = changePanel { it.withUnit(option) }

    // g ⇄ kg・ml ⇄ L。打った数はそのままで、単位だけを替え、次に開いたときのために覚える。
    fun togglePanelUnit() {
        val panel = state.value.panel ?: return
        val unit = panel.toggledUnitLabel ?: return

        changePanel { it.copy(unitLabel = unit) }
        viewModelScope.launch {
            repository.rememberUnit(ownerScope, panel.item.name, unit)
            refreshMemory(panel.item)
        }
    }

    private suspend fun refreshMemory(item: InventoryItem) {
        val memory = repository.amountMemory(ownerScope, item.name)

        changePanel(item.id) { it.copy(memory = memory) }
    }

    // itemId を渡すと、その食材のパネルが開いているときだけ変える（送っている間に、別の食材を開くことがある）。
    private fun changePanel(itemId: String? = null, transform: (InventoryPanel) -> InventoryPanel) =
        mutableState.update { current ->
            current.copy(panel = current.panel?.let { if (itemId == null || it.item.id == itemId) transform(it) else it })
        }

    // 「使った」「買い足した」、有無だけの食材の「なくなった」「ある」。
    fun adjust(operation: InventoryOperation) {
        val panel = state.value.panel ?: return
        val itemId = panel.item.id

        if (itemId in running || state.value.isReadOnly) return
        if (operation == InventoryOperation.Increase && !panel.isStockUnit) return

        val quantity = when (val input = panel.stockQuantity()) {
            is StockQuantityInput.Invalid -> return changePanel { it.copy(errorMessage = input.message) }
            is StockQuantityInput.Valid -> input.quantity
        }
        val created = InventoryAdjustment(createId(), itemId, quantity, panel.item.stockUnitCode, operation, allocations = panel.allocations(quantity))
        val adjustment = unconfirmed[itemId]?.takeIf { created.copy(transactionId = it.transactionId) == it } ?: created

        run(
            itemId,
            failureMessage = "在庫数量を変更できませんでした。",
            onFailure = { kind ->
                if (kind == FailureKind.Offline || kind == FailureKind.Server) unconfirmed[itemId] = adjustment else unconfirmed.remove(itemId)
            },
        ) {
            val adjusted = repository.adjust(ownerScope, adjustment, panel.amountToRemember())

            unconfirmed.remove(itemId)
            // 量を直しても、行は動かさない。
            show(adjusted, keepsOrder = true)
            changePanel(itemId) { it.copy(quantityText = initialQuantityInput(it.unitLabel)) }
            refreshMemory(panel.item)
        }
    }

    // 1つの食材の操作を送る。終わるまで、その食材のほかの操作は受け付けない。
    private fun run(itemId: String, failureMessage: String, onFailure: (FailureKind) -> Unit = {}, block: suspend () -> Unit) {
        running += itemId
        changePanel { it.copy(isRunning = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                block()
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                onFailure(failureKindOf(error))
                changePanel(itemId) { it.copy(errorMessage = failureMessage + userMessageOf(error)) }
            } finally {
                running -= itemId
                changePanel(itemId) { it.copy(isRunning = false) }
            }
        }
    }

    // null は、フォームを閉じる。
    fun showItemForm(form: InventoryItemForm?) = changePanel { it.withForm(form) }

    fun submitItemForm() {
        val panel = state.value.panel ?: return
        val form = panel.form ?: return
        val itemId = panel.item.id

        if (itemId in running || state.value.isReadOnly) return

        val valid = when (val result = form.toChange(panel.item)) {
            is InventoryItemFormResult.Invalid -> return changePanel { it.copy(errorMessage = result.message) }
            InventoryItemFormResult.Unchanged -> return showItemForm(null)
            is InventoryItemFormResult.Valid -> result
        }

        run(itemId, form.failureMessage) {
            show(repository.change(ownerScope, panel.item, valid.change, valid.enteredExpiry))
            // 量の意味が変わるので、このあとの増減は、新しい操作。
            unconfirmed.remove(itemId)
            changePanel(itemId) { it.withForm(null) }
            valid.decidedUnit?.let { repository.rememberPurchaseUnit(ownerScope, panel.item.name, it, panel.item.trackingMode) }
            refreshMemory(panel.item)
        }
    }

    fun deleteItem() {
        val itemId = state.value.panel?.item?.id ?: return

        if (itemId in running || state.value.isReadOnly) return

        // 一覧から消えるので、パネルも閉じる。
        run(itemId, "在庫を削除できませんでした。") { show(repository.delete(ownerScope, itemId)) }
    }

    fun openRegistration() = changeRegistration { it.copy(isOpen = true) }

    fun closeRegistration() = changeRegistration { it.copy(isOpen = false, added = emptyList(), errorMessage = null) }

    fun changeRegistrationDraft(transform: (InventoryRegistrationDraft) -> InventoryRegistrationDraft) =
        changeRegistration { it.copy(draft = transform(it.draft), errorMessage = null) }

    fun renameRegistration(name: String) {
        changeRegistrationDraft { it.rename(name, items.orEmpty()) }
        preferring?.cancel()
        preferring = viewModelScope.launch {
            val memory = repository.amountMemory(ownerScope, name)

            changeRegistration { it.copy(draft = it.draft.withMemory(memory)) }
        }
    }

    // 選んだ g・kg などは、次に追加するときのために覚える。
    fun chooseRegistrationUnit(unit: RegistrationUnit) {
        preferring?.cancel()
        changeRegistrationDraft { it.withUnit(unit) }
        viewModelScope.launch { repository.rememberUnit(ownerScope, state.value.registration.draft.name, unit.inputLabel) }
    }

    // 換算の量の単位。g・kg などは、次のために覚える。
    fun chooseRegistrationPurchaseUnit(quantityUnitLabel: String) {
        preferring?.cancel()
        changeRegistrationDraft { it.withPurchaseUnit(it.purchaseUnit.copy(quantityUnitLabel = quantityUnitLabel)) }
        viewModelScope.launch { repository.rememberUnit(ownerScope, state.value.registration.draft.name, quantityUnitLabel) }
    }

    fun register() {
        val sheet = state.value.registration

        if (sheet.isSubmitting || !state.value.canRegister) return
        sheet.draft.errorMessage()?.let { message -> return changeRegistration { it.copy(errorMessage = message) } }

        val created = sheet.draft.toRegistration(createId(), today = todayInJapan())
        val registration = unconfirmedRegistration?.takeIf { created.copy(transactionId = it.transactionId) == it } ?: created

        changeRegistration { it.copy(isSubmitting = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                repository.register(ownerScope, registration)
                unconfirmedRegistration = null
                changeRegistration {
                    // 送っている間に打ち直した入力は、消さない。
                    val isEdited = it.draft.name != sheet.draft.name || it.draft.quantityText != sheet.draft.quantityText

                    it.copy(draft = if (isEdited) it.draft else it.draft.next(), added = it.added + registration.addedLabel())
                }
                refresh()
                registration.lot?.purchaseUnit?.let { unit ->
                    launch { repository.rememberPurchaseUnit(ownerScope, registration.ingredientName, unit, registration.trackingMode) }
                }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error

                val kind = failureKindOf(error)

                unconfirmedRegistration = registration.takeIf { kind == FailureKind.Offline || kind == FailureKind.Server }
                changeRegistration { it.copy(errorMessage = "在庫に追加できませんでした。${userMessageOf(error)}") }
            } finally {
                changeRegistration { it.copy(isSubmitting = false) }
            }
        }
    }

    private fun changeRegistration(transform: (InventoryRegistrationSheet) -> InventoryRegistrationSheet) =
        mutableState.update { it.copy(registration = transform(it.registration)) }

    private fun change(transform: (InventoryUiState) -> InventoryUiState) {
        mutableState.update(transform)
        arrange()
    }

    private fun arrange() {
        val items = items ?: return
        val current = state.value
        val keptRanks = ranks

        arranging?.cancel()
        arranging = viewModelScope.launch {
            val today = todayInJapan()
            val (by, hideOutOfStock) = current.settings
            val (newRanks, arrangement) = withContext(computation) {
                val newRanks = keptRanks ?: rankTiles(items, today)

                newRanks to arrangeInventory(items, by, current.query, hideOutOfStock, today, newRanks, keptItemId = current.panel?.item?.id)
            }

            // 取り消された古い計算は、ここまで来ない。
            ranks = newRanks
            mutableState.update { it.copy(arrangement = arrangement, itemCount = items.size) }
        }
    }
}
