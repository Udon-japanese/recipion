package app.recipion.shared.shopping

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.recipion.shared.inventory.InventoryItem
import app.recipion.shared.inventory.InventoryPurchaseSyncer
import app.recipion.shared.inventory.InventoryRepository
import app.recipion.shared.inventory.PersonalExpiry
import app.recipion.shared.inventory.PurchaseSyncResult
import app.recipion.shared.itemcategory.preloadItemCategories
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

data class ShoppingMemoUiState(
    val isLoading: Boolean = true,
    val isGuest: Boolean = true,
    val items: List<ShoppingItem> = emptyList(),
    val purchasedItems: List<ShoppingItem> = emptyList(),
    val stores: List<ShoppingStore> = emptyList(),
    val isGroupedByStore: Boolean = false,
    // 今いる店（店ごとの表示で選ぶ）。null は、すべての店。
    val currentStoreId: String? = null,
    // 足す欄の入力。
    val addForm: ShoppingItemForm = ShoppingItemForm(),
    val branches: List<ShoppingBranchView> = emptyList(),
    // 開いているシート（なければ null）。
    val sheet: ShoppingSheet? = null,
    // 開いている「まとめて追加」（なければ null）。
    val bulkAdd: ShoppingBulkAdd? = null,
    // 決めた条件つきのメモ（「元に戻す」を出している間だけ）。
    val decidedBranchId: String? = null,
    // 購入の確定の途中（していなければ null）。
    val purchaseStep: PurchaseStep? = null,
    // 購入を在庫へ送った結果。
    val purchaseSync: PurchaseSyncResult = PurchaseSyncResult(),
    // 送っていない変更の数（ゲストは 0）。
    val pendingCount: Int = 0,
    val syncFailed: Boolean = false,
    // ログインする前のメモと購入を移すか、聞く。null は、聞かない。
    val guestAdoption: GuestAdoption? = null,
    val errorMessage: String? = null,
) {
    val canAdd: Boolean get() = addForm.draft.name.isNotBlank()
    val canSort: Boolean get() = items.size >= 2
    val checkedItems: List<ShoppingItem> get() = items.filter { it.status == ShoppingItemStatus.Checked }
    val storeGroups: List<ShoppingStoreGroup> get() = groupShoppingByStore(items, branches, stores, currentStoreId)
}

// まだ買っていない項目の数と、在庫へ送っていない購入の数。
data class GuestAdoption(val itemCount: Int, val purchaseCount: Int)

data class ShoppingItemForm(
    val draft: ShoppingItemDraft = ShoppingItemDraft(),
    val amountChoices: List<ShoppingAmountChoice> = emptyList(),
    val unitChips: List<String> = emptyList(),
)

// シートで何をしているか。
sealed interface ShoppingSheetTarget {
    data class EditItem(val itemId: String) : ShoppingSheetTarget

    // 条件つきのメモの、片方の側に足す（足しても閉じない）。
    data class AddToBranch(val branchId: String, val side: BranchSide) : ShoppingSheetTarget

    data object CreateBranch : ShoppingSheetTarget

    data class EditBranch(val branchId: String, val conditionItemId: String) : ShoppingSheetTarget
}

data class ShoppingSheet(
    val target: ShoppingSheetTarget,
    val form: ShoppingItemForm,
    // 条件つきのメモを作る・直すときだけ。
    val branchFields: ShoppingBranchFields? = null,
    val errorMessage: String? = null,
)

// 変更をまとめて送るまで待つ時間。
private const val SYNC_DEBOUNCE_MS = 1_000L

class ShoppingMemoViewModel(
    private val ownerScope: OwnerScope,
    private val syncer: ShoppingSyncer,
    private val purchases: InventoryPurchaseSyncer,
    private val inventory: InventoryRepository,
) : ViewModel() {
    private val store = syncer.store
    private val mutableState = MutableStateFlow(ShoppingMemoUiState(isGuest = ownerScope is OwnerScope.Guest))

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
                        purchasedItems = purchasedShoppingItems(stored.items),
                        branches = listBranchViews(stored),
                        stores = stored.stores.sortedBy { store -> store.sortOrder },
                        // 店を足したら、書いた行をその店で読み直す。
                        bulkAdd = it.bulkAdd?.copy(lines = readShoppingMemo(it.bulkAdd.text, stored)),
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
                combine(store.watch(OwnerScope.Guest), purchases.watchCount(OwnerScope.Guest)) { guest, purchaseCount ->
                    val itemCount = guest.items.count { it.status != ShoppingItemStatus.Purchased && it.branchId == null }

                    GuestAdoption(itemCount, purchaseCount).takeIf { hasShoppingMemoToAdopt(guest) || purchaseCount > 0 }
                }.collect { adoption ->
                    mutableState.update { it.copy(guestAdoption = adoption.takeIf { !adoptionDismissed }) }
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

        open(ShoppingSheetTarget.EditItem(id), draftOf(item))
    }

    fun startAddToBranch(branchId: String, side: BranchSide) =
        open(ShoppingSheetTarget.AddToBranch(branchId, side), ShoppingItemDraft())

    fun startCreateBranch() {
        val error = tooManyBranchesError(memo)

        if (error != null) {
            mutableState.update { it.copy(errorMessage = error) }
        } else {
            open(ShoppingSheetTarget.CreateBranch, ShoppingItemDraft(), ShoppingBranchFields())
        }
    }

    fun startEditBranch(view: ShoppingBranchView) {
        val item = view.conditionItem ?: return

        open(ShoppingSheetTarget.EditBranch(view.branch.id, item.id), draftOf(item), fieldsOf(view.branch))
    }

    private fun open(target: ShoppingSheetTarget, draft: ShoppingItemDraft, branchFields: ShoppingBranchFields? = null) {
        mutableState.update { it.copy(sheet = ShoppingSheet(target, formOf(draft), branchFields), errorMessage = null) }
    }

    private fun changeSheet(change: (ShoppingSheet) -> ShoppingSheet) {
        mutableState.update { state -> state.copy(sheet = state.sheet?.let { change(it).copy(errorMessage = null) }) }
    }

    fun changeSheetDraft(change: (ShoppingItemDraft) -> ShoppingItemDraft) =
        changeSheet { it.copy(form = formOf(change(it.form.draft))) }

    // 新しく足すときだけ、前の買い方で、ほかの欄を埋める。
    fun renameSheetDraft(name: String) = changeSheet {
        val isNew = it.target is ShoppingSheetTarget.AddToBranch || it.target is ShoppingSheetTarget.CreateBranch

        it.copy(form = formOf(if (isNew) it.form.draft.rename(name, memo) else it.form.draft.rename(name)))
    }

    fun changeBranchFields(fields: ShoppingBranchFields) = changeSheet { it.copy(branchFields = fields) }

    fun closeSheet() {
        mutableState.update { it.copy(sheet = null) }
    }

    fun saveSheet() {
        val sheet = state.value.sheet ?: return
        val draft = sheet.form.draft
        val fields = sheet.branchFields
        val error = draft.errorMessage() ?: fields?.errorMessage()

        if (error != null) {
            mutableState.update { it.copy(sheet = sheet.copy(errorMessage = error)) }
            return
        }

        // 条件つきのメモに足すときは、続けて足せるように、閉じずに空に戻す。
        val nextSheet = sheet.copy(form = formOf(draft.next()), errorMessage = null)
            .takeIf { sheet.target is ShoppingSheetTarget.AddToBranch }

        mutableState.update { it.copy(sheet = nextSheet) }
        write {
            store.update(ownerScope) { current ->
                when (val target = sheet.target) {
                    is ShoppingSheetTarget.EditItem -> editItemChange(target.itemId, draft, current)

                    is ShoppingSheetTarget.AddToBranch ->
                        // 足している間に、ほかの端末で消された条件つきのメモには、足さない。
                        if (current.branches.none { it.id == target.branchId }) {
                            ShoppingMemoChange()
                        } else {
                            withMemory(
                                createShoppingItem(draft, current).copy(branchId = target.branchId, branchSide = target.side),
                                current,
                                isConversionChosen = draft.inventoryConversion != null,
                            )
                        }

                    ShoppingSheetTarget.CreateBranch -> createBranchChange(checkNotNull(fields), draft, current)

                    is ShoppingSheetTarget.EditBranch ->
                        editItemChange(target.conditionItemId, draft, current) +
                            ShoppingMemoChange(
                                put = current.branches.filter { it.id == target.branchId }.map { checkNotNull(fields).applyTo(it) },
                            )
                }
            }
        }
    }

    fun startBulkAdd(branch: ShoppingSheetTarget.AddToBranch? = null) {
        mutableState.update { it.copy(bulkAdd = ShoppingBulkAdd(branch), errorMessage = null) }
    }

    fun closeBulkAdd() {
        mutableState.update { it.copy(bulkAdd = null) }
    }

    private fun changeBulkAdd(change: (ShoppingBulkAdd) -> ShoppingBulkAdd) {
        mutableState.update { state -> state.copy(bulkAdd = state.bulkAdd?.let(change)) }
    }

    fun changeBulkText(text: String) =
        changeBulkAdd { it.copy(text = text, lines = readShoppingMemo(text, memo), errorMessage = null) }

    // 書いた店が登録にないとき、その店を足す。
    fun addBulkStore(name: String) {
        val error = saveStore(name)

        changeBulkAdd { it.copy(errorMessage = error) }
    }

    fun saveBulkAdd() {
        val bulk = state.value.bulkAdd?.takeIf { it.lines.isNotEmpty() } ?: return
        val error = bulkAddError(bulk.lines)

        if (error != null) return changeBulkAdd { it.copy(errorMessage = error) }

        closeBulkAdd()
        write {
            store.update(ownerScope) { current ->
                // 書いている間に、ほかの端末で消された条件つきのメモには、足さない。
                if (bulk.branch != null && current.branches.none { it.id == bulk.branch.branchId }) {
                    ShoppingMemoChange()
                } else {
                    bulkAddChange(bulk.lines, current, bulk.branch)
                }
            }
        }
    }

    // 直している間に、ほかの端末で消された項目は、戻さない。
    private fun editItemChange(itemId: String, draft: ShoppingItemDraft, current: ShoppingMemoData): ShoppingMemoChange =
        current.items.find { it.id == itemId }
            ?.let {
                withMemory(
                    draft.applyTo(it, isoTimestampNow()),
                    current,
                    isConversionChosen = draft.inventoryConversion != null && draft.inventoryConversion != it.inventoryConversion,
                )
            }
            ?: ShoppingMemoChange()

    private var beforeDecision: ShoppingMemoData? = null

    fun decideBranch(branchId: String, side: BranchSide) {
        write {
            store.update(ownerScope) { current ->
                beforeDecision = current
                decideBranchChange(current, branchId, side)
            }
            mutableState.update { it.copy(decidedBranchId = branchId) }
        }
    }

    fun undoDecision() {
        val branchId = state.value.decidedBranchId ?: return
        val before = beforeDecision ?: return

        dismissDecision()
        write { store.update(ownerScope) { undoDecisionChange(before, branchId) } }
    }

    fun dismissDecision() {
        mutableState.update { it.copy(decidedBranchId = null) }
    }

    fun removeBranch(branchId: String) {
        write { store.update(ownerScope) { removeBranchChange(it, branchId) } }
    }

    // 「購入確定」。換算の決まらないものや、残っている在庫の単位に直せないものがあれば、先に、在庫に入れる量を聞く。在庫に入るものがなければ、確かめずに確定する。
    fun startPurchase() {
        val tracked = memo.checkedItems().filter { it.isInventoryTracked }

        if (tracked.isEmpty()) return confirmPurchase()

        viewModelScope.launch {
            val stocked = cachedInventory()
            val unknown = tracked.filter { it.needsConversionQuestion() || it.unconvertibleStockUnit(stocked) != null }

            if (unknown.isEmpty()) {
                mutableState.update { it.copy(purchaseStep = PurchaseStep.Confirm(tracked.size)) }
            } else {
                askAmounts(unknown, stocked)
            }
        }
    }

    // 端末の控え（通信できないときも確定できるように）。控えが古くて外れたときは、サーバーが断る。
    private suspend fun cachedInventory(): List<InventoryItem> =
        (ownerScope as? OwnerScope.User)?.let { inventory.cached(it) }?.items.orEmpty()

    private fun askAmounts(items: List<ShoppingItem>, stocked: List<InventoryItem>) {
        val questions = items.map { purchaseQuestionOf(it, memo, stocked) }

        mutableState.update { it.copy(purchaseStep = PurchaseStep.AskAmounts(questions)) }
    }

    fun changePurchaseAmount(itemId: String, draft: PurchaseAmountDraft) = updateQuestions { question ->
        if (question.item.id == itemId) question.copy(draft = draft, errorMessage = null) else question
    }

    private fun updateQuestions(change: (PurchaseQuestion) -> PurchaseQuestion) {
        mutableState.update { state ->
            val step = state.purchaseStep as? PurchaseStep.AskAmounts ?: return@update state

            state.copy(purchaseStep = step.copy(questions = step.questions.map(change)))
        }
    }

    fun cancelPurchase() {
        mutableState.update { it.copy(purchaseStep = null) }
    }

    fun confirmPurchase() {
        val questions = (state.value.purchaseStep as? PurchaseStep.AskAmounts)?.questions.orEmpty()

        if (questions.any { it.validated().errorMessage != null }) return updateQuestions { it.validated() }

        // 前に送った結果は消す（今回の結果と見間違えないように）。
        mutableState.update { it.copy(purchaseStep = null, purchaseSync = PurchaseSyncResult()) }
        write {
            // 聞いた量を、換算として項目に入れ、次から使えるように覚える。聞いている間に消された項目は、戻さない。
            questions.forEach { question ->
                store.update(ownerScope) { current ->
                    current.items.find { it.id == question.item.id }
                        ?.let { question.draft.applyTo(it, isoTimestampNow()) }
                        ?.let { ShoppingMemoChange(put = listOf(it)) + rememberConversionChange(current, it, nowMillis()) }
                        ?: ShoppingMemoChange()
                }
            }

            val personalExpiryOf = (ownerScope as? OwnerScope.User)?.let { inventory.personalExpiries(it) } ?: { PersonalExpiry() }

            when (val result = store.confirmPurchase(ownerScope, personalExpiryOf = personalExpiryOf)) {
                is ConfirmPurchaseResult.MissingConversion -> askAmounts(result.items, cachedInventory())
                ConfirmPurchaseResult.Confirmed -> syncPurchases()
            }
        }
    }

    // 送るのは、買い物メモの同期とは別に行う（片方が失敗しても、もう片方は進める）。
    private fun syncPurchases() {
        val user = ownerScope as? OwnerScope.User ?: return

        viewModelScope.launch {
            val result = purchases.sync(user)

            mutableState.update { it.copy(purchaseSync = result) }
            if (result.syncedCount > 0 || inventory.cached(user) == null) refreshInventoryCache(user)
        }
    }

    // 次の確定のときに、いまの在庫の単位で確かめられるように、控えを新しくする。
    private suspend fun refreshInventoryCache(user: OwnerScope.User) {
        try {
            inventory.load(user)
        } catch (error: Throwable) {
            // 読めなくても、買い物メモは使える。
            if (error is CancellationException) throw error
        }
    }

    // 断られた購入を、在庫に入れずに消す。
    fun discardPurchase(transactionId: String) {
        write {
            purchases.discard(transactionId)
            syncPurchases()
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
        val usedAt = nowMillis()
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

    fun removeItems(confirmed: List<ShoppingItem>) {
        write { store.update(ownerScope) { removeItemsChange(it, confirmed) } }
    }

    fun adoptGuest() {
        val user = ownerScope as? OwnerScope.User ?: return

        mutableState.update { it.copy(guestAdoption = null) }
        write {
            store.adoptGuest(user)
            syncPurchases()
        }
    }

    fun dismissGuestAdoption() {
        adoptionDismissed = true
        mutableState.update { it.copy(guestAdoption = null) }
    }

    // 開いたとき・前面に戻ったときに呼ぶ。
    fun sync() {
        val user = ownerScope as? OwnerScope.User ?: return

        viewModelScope.launch { runSync(user) }
        syncPurchases()
    }

    // 続けて書いたときは、まとめて送る。送っている最中の同期は止めない（待つのは、始める前だけ）。
    private fun scheduleSync() {
        val user = ownerScope as? OwnerScope.User ?: return

        debounceJob?.cancel()
        debounceJob = viewModelScope.launch {
            delay(SYNC_DEBOUNCE_MS)
            // 送っている最中に、次の書き込みで止められないよう、別に始める。
            viewModelScope.launch { runSync(user) }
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
