package app.recipion.shared.shopping

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.recipion.shared.itemcategory.preloadItemCategories
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

data class ShoppingMemoUiState(
    val isLoading: Boolean = true,
    val items: List<ShoppingItem> = emptyList(),
    val stores: List<ShoppingStore> = emptyList(),
    val isGroupedByStore: Boolean = false,
    // 今いる店（店ごとの表示で選ぶ）。null は、すべての店。
    val currentStoreId: String? = null,
    // 足す欄の入力。
    val addForm: ShoppingItemForm = ShoppingItemForm(),
    // 直しているシート（開いていなければ null）。
    val edit: ShoppingItemEdit? = null,
    // 送っていない変更の数（ゲストは 0）。
    val pendingCount: Int = 0,
    val syncFailed: Boolean = false,
    // ログインする前のメモを移すか、聞く（まだ買っていない項目の数）。null は、聞かない。
    val guestAdoptionItemCount: Int? = null,
    val errorMessage: String? = null,
) {
    val canAdd: Boolean get() = addForm.draft.name.isNotBlank()
    val canSort: Boolean get() = items.size >= 2
    val storeGroups: List<ShoppingStoreGroup> get() = groupShoppingByStore(items, stores, currentStoreId)
}

data class ShoppingItemForm(
    val draft: ShoppingItemDraft = ShoppingItemDraft(),
    val amountChoices: List<ShoppingAmountChoice> = emptyList(),
    val unitChips: List<String> = emptyList(),
)

data class ShoppingItemEdit(
    val itemId: String,
    val form: ShoppingItemForm,
    val errorMessage: String? = null,
)

// 変更をまとめて送るまで待つ時間。
private const val SYNC_DEBOUNCE_MS = 1_000L

@OptIn(ExperimentalTime::class)
class ShoppingMemoViewModel(
    private val ownerScope: OwnerScope,
    private val syncer: ShoppingSyncer,
) : ViewModel() {
    private val store = syncer.store
    private val mutableState = MutableStateFlow(ShoppingMemoUiState())

    val state: StateFlow<ShoppingMemoUiState> = mutableState.asStateFlow()

    private var memo = ShoppingMemoData()
    private var debounceJob: Job? = null
    private var adoptionDismissed = false

    init {
        viewModelScope.launch {
            store.watch(ownerScope).collect { stored ->
                memo = stored
                mutableState.update {
                    it.copy(
                        isLoading = false,
                        items = visibleShoppingItems(stored.items),
                        stores = stored.stores.sortedBy { store -> store.sortOrder },
                        currentStoreId = it.currentStoreId?.takeIf { id -> stored.stores.any { store -> store.id == id } },
                    )
                }
            }
        }
        // 開いたときに一度だけ、カテゴリのない項目を埋める。
        viewModelScope.launch {
            withContext(Dispatchers.Default) { preloadItemCategories() }
            write { store.update(ownerScope) { ShoppingMemoChange(put = categorizeUnassignedItems(it.items)) } }
        }

        if (ownerScope is OwnerScope.User) {
            viewModelScope.launch {
                store.watchPendingCount(ownerScope).collect { count -> mutableState.update { it.copy(pendingCount = count) } }
            }
            viewModelScope.launch {
                store.watch(OwnerScope.Guest).collect { guest ->
                    val count = guest.items.count { it.status != ShoppingItemStatus.Purchased && it.branchId == null }
                    val ask = !adoptionDismissed && hasShoppingMemoToAdopt(guest)
                    mutableState.update { it.copy(guestAdoptionItemCount = if (ask) count else null) }
                }
            }
            sync()
        }
    }

    fun changeAddDraft(change: (ShoppingItemDraft) -> ShoppingItemDraft) {
        mutableState.update { it.copy(addForm = formOf(change(it.addForm.draft)), errorMessage = null) }
    }

    // 足す欄の名前を変える（前の買い方で、ほかの欄を埋める）。
    fun renameAddDraft(name: String) = changeAddDraft { it.rename(name, memo) }

    fun add() {
        val draft = state.value.addForm.draft
        val error = draft.errorMessage()

        if (error != null) {
            mutableState.update { it.copy(errorMessage = error) }
            return
        }

        mutableState.update { it.copy(addForm = ShoppingItemForm(draft.next())) }
        write { store.update(ownerScope) { withMemory(createShoppingItem(draft, it), it, isConversionChosen = draft.inventoryConversion != null) } }
    }

    fun startEdit(id: String) {
        val item = memo.items.find { it.id == id } ?: return

        mutableState.update { it.copy(edit = ShoppingItemEdit(id, formOf(draftOf(item)))) }
    }

    fun changeEditDraft(change: (ShoppingItemDraft) -> ShoppingItemDraft) {
        mutableState.update { state ->
            state.copy(edit = state.edit?.let { it.copy(form = formOf(change(it.form.draft)), errorMessage = null) })
        }
    }

    fun cancelEdit() {
        mutableState.update { it.copy(edit = null) }
    }

    fun saveEdit() {
        val edit = state.value.edit ?: return
        val draft = edit.form.draft
        val error = draft.errorMessage()

        mutableState.update { it.copy(edit = if (error == null) null else edit.copy(errorMessage = error)) }
        if (error != null) return

        write {
            store.update(ownerScope) { current ->
                // 直している間に、ほかの端末で消された項目は、戻さない。
                current.items.find { it.id == edit.itemId }
                    ?.let {
                        withMemory(
                            draft.applyTo(it, isoTimestampNow()),
                            current,
                            isConversionChosen = draft.inventoryConversion != null && draft.inventoryConversion != it.inventoryConversion,
                        )
                    }
                    ?: ShoppingMemoChange()
            }
        }
    }

    fun toggle(id: String) {
        write {
            store.update(ownerScope) { current ->
                ShoppingMemoChange(put = current.items.filter { it.id == id }.map { toggleShoppingItem(it) })
            }
        }
    }

    fun sortByCategory(reversed: Boolean) {
        write {
            store.update(ownerScope) { current ->
                ShoppingMemoChange(put = sortItemsByCategory(current.items.filter { it.branchId == null }, reversed))
            }
        }
    }

    private fun formOf(draft: ShoppingItemDraft) = 
        ShoppingItemForm(draft, listAmountChoices(draft.name, memo), listShoppingUnitChips(draft.name, memo))

    // 足した・直した項目を、その食材の前の買い方・いつも買う店として覚える。換算は、自分で決めたときだけ覚える。
    private fun withMemory(item: ShoppingItem, current: ShoppingMemoData, isConversionChosen: Boolean): ShoppingMemoChange {
        val usedAt = Clock.System.now().toEpochMilliseconds().toDouble()
        val conversionChange = if (isConversionChosen) rememberConversionChange(current, item, usedAt) else ShoppingMemoChange()

        return ShoppingMemoChange(put = listOfNotNull(item, item.toMemory(usedAt))) +
            rememberStoreChange(current, item) +
            conversionChange
    }

    fun setGroupedByStore(grouped: Boolean) {
        mutableState.update { it.copy(isGroupedByStore = grouped) }
    }

    fun selectCurrentStore(storeId: String?) {
        mutableState.update { it.copy(currentStoreId = storeId) }
    }

    // 店を足す・名前を変える。できなければ、理由の文を返す（店を足せたら、onAdded に、その店の ID を渡す）。
    fun saveStore(name: String, editingId: String? = null, onAdded: (String) -> Unit = {}): String? {
        storeNameError(name, memo.stores, editingId)?.let { return it }

        val added = if (editingId == null) createShoppingStore(name, memo.stores) else null

        write {
            store.update(ownerScope) { current ->
                ShoppingMemoChange(
                    put = added?.let(::listOf)
                        ?: current.stores.filter { it.id == editingId }.map { it.copy(name = name.trim()) },
                )
            }
        }
        added?.let { onAdded(it.id) }

        return null
    }

    fun removeStore(storeId: String) {
        write { store.update(ownerScope) { removeStoreChange(it, storeId) } }
        changeAddDraft { if (it.storeId == storeId) it.withStore(null) else it }
    }

    fun delete(id: String) {
        write { store.delete(ownerScope, ShoppingRecordKind.Item, id) }
    }

    fun adoptGuest() {
        val user = ownerScope as? OwnerScope.User ?: return

        mutableState.update { it.copy(guestAdoptionItemCount = null) }
        write { store.adoptGuest(user) }
    }

    fun dismissGuestAdoption() {
        adoptionDismissed = true
        mutableState.update { it.copy(guestAdoptionItemCount = null) }
    }

    // 開いたとき・前面に戻ったときに呼ぶ。
    fun sync() {
        val user = ownerScope as? OwnerScope.User ?: return

        viewModelScope.launch { runSync(user) }
    }

    // 続けて書いたときは、まとめて送る。送っている最中の同期は止めない（待つのは、始める前だけ）。
    private fun scheduleSync() {
        if (ownerScope !is OwnerScope.User) return

        debounceJob?.cancel()
        debounceJob = viewModelScope.launch {
            delay(SYNC_DEBOUNCE_MS)
            sync()
        }
    }

    private suspend fun runSync(user: OwnerScope.User) {
        try {
            syncer.sync(user)
            mutableState.update { it.copy(syncFailed = false) }
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            // オフラインなど。変更は端末に残り、次の同期で送る。
            mutableState.update { it.copy(syncFailed = true) }
        }
    }

    private fun write(action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                action()
                scheduleSync()
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                mutableState.update { it.copy(errorMessage = "保存できませんでした") }
            }
        }
    }
}
