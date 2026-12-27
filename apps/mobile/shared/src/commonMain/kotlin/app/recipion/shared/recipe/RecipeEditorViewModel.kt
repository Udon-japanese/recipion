package app.recipion.shared.recipe

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.recipion.shared.api.userMessageOf
import app.recipion.shared.shopping.OwnerScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.milliseconds

// 打つのが止まってから、書きかけを端末に残すまで。
private val KEEP_DELAY = 500.milliseconds

// 保存の前に聞くこと。
enum class RecipeSaveConfirmation { Publish, Overwrite }

data class RecipeEditorUiState(
    // 開けるまで null。
    val stored: StoredRecipeDraft? = null,
    // アプリの側で文章や量を入れ替えた回数（入力欄は、変わったら作り直す）。
    val replacedCount: Int = 0,
    // 前の書きかけを開いた。
    val isResumed: Boolean = false,
    val isLoading: Boolean = false,
    val isMissing: Boolean = false,
    val checked: CheckedRecipeDraft? = null,
    val isChecking: Boolean = false,
    val isSaving: Boolean = false,
    val confirmation: RecipeSaveConfirmation? = null,
    val errorMessage: String? = null,
    val savedPublicId: String? = null,
    // 取り込んだもとのレシピが、また変わっていた（比べ直す）。
    val isParentChanged: Boolean = false,
) {
    val draft: RecipeDraft? get() = stored?.draft

    // 引用元のあるレシピは、公開できない。
    val canPublish: Boolean get() = draft?.sourceUrl.isNullOrBlank()

    val isWorking: Boolean get() = isLoading || isChecking || isSaving
}

// レシピを書く・直す。
class RecipeEditorViewModel(
    private val ownerScope: OwnerScope.User,
    private val kind: RecipeEditorKind,
    private val recipeId: String,
    private val repository: RecipeRepository,
    private val createPublicId: () -> String = ::createRecipePublicId,
) : ViewModel() {
    private val mutableState = MutableStateFlow(RecipeEditorUiState())

    val state: StateFlow<RecipeEditorUiState> = mutableState.asStateFlow()

    private val name = draftName(kind, recipeId)

    private var keeping: Job? = null

    private var hasEdits = false

    // 画面を開いたとき。書きかけがあれば、その続きから。
    fun start() {
        if (state.value.stored != null || state.value.isLoading) return

        mutableState.value = RecipeEditorUiState(isLoading = true)
        viewModelScope.launch {
            val kept = repository.keptDraft(ownerScope, name)

            if (kept == null) load() else show(kept, isResumed = kind != RecipeEditorKind.Merge)
        }
    }

    // 書きかけを捨てて、初めから（保存済みのレシピは、保存した内容から）。
    fun startOver() {
        if (state.value.isWorking) return

        keeping?.cancel()
        mutableState.update { it.copy(isLoading = true, errorMessage = null) }
        viewModelScope.launch {
            repository.discardDraft(ownerScope, name)
            load()
        }
    }

    private suspend fun load() {
        try {
            val stored = when (kind) {
                RecipeEditorKind.New -> StoredRecipeDraft(
                    newRecipeDraft(repository.cachedHouseholdSize(ownerScope)?.value, createPublicId()),
                    savedVisibility = RecipeVisibility.Private,
                    isYieldTouched = false,
                )
                RecipeEditorKind.Edit -> repository.openDraft(ownerScope, recipeId)
                    ?.let { StoredRecipeDraft(it, savedVisibility = it.visibility, isYieldTouched = true) }
                RecipeEditorKind.Fork -> repository.openForkDraft(ownerScope, recipeId, createPublicId())
                    ?.let { StoredRecipeDraft(it, savedVisibility = RecipeVisibility.Private, isYieldTouched = true) }
                RecipeEditorKind.Merge -> null
            }

            if (stored == null) mutableState.value = RecipeEditorUiState(isMissing = true) else show(stored, isResumed = false)
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            mutableState.update { it.copy(isLoading = false, errorMessage = "レシピを読み込めませんでした。${userMessageOf(error)}") }
        }
    }

    private fun show(stored: StoredRecipeDraft, isResumed: Boolean) {
        hasEdits = isResumed
        mutableState.update { RecipeEditorUiState(stored = stored, replacedCount = it.replacedCount + 1, isResumed = isResumed) }
    }

    // 画面を閉じたとき。書きかけでなければ、次に開いたときに、最新の内容を読み直す。
    // 取り込んだ結果は、開くたびに比べ直して作るので、残さない。
    fun close() {
        if (!hasEdits || kind == RecipeEditorKind.Merge) reset()
    }

    // 保存し終えたときなど。次に開いたときに、初めから読む。
    fun reset() {
        hasEdits = false
        mutableState.update { RecipeEditorUiState(replacedCount = it.replacedCount) }
    }

    fun edit(change: (RecipeDraft) -> RecipeDraft) {
        val stored = state.value.stored ?: return
        val changed = change(stored.draft)

        if (changed == stored.draft) return

        val isYieldTouched = stored.isYieldTouched || changed.yieldText != stored.draft.yieldText

        mutableState.update { it.copy(stored = stored.copy(draft = changed, isYieldTouched = isYieldTouched)) }
        keepLater()
    }

    // アプリが終わっても続きから書けるよう、端末に残す。
    private fun keepLater() {
        hasEdits = true
        keeping?.cancel()
        keeping = viewModelScope.launch {
            delay(KEEP_DELAY)
            state.value.stored?.let { repository.keepDraft(ownerScope, name, it) }
        }
    }

    // 保存前の確認を開いたとき・手直ししたとき。
    fun check(edit: RecipeDraftEdit? = null) {
        if (state.value.isWorking) return

        mutableState.update { it.copy(isChecking = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                runCheck(edit)
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                mutableState.update { it.copy(errorMessage = "確認できませんでした。${userMessageOf(error)}") }
            } finally {
                mutableState.update { it.copy(isChecking = false) }
            }
        }
    }

    private suspend fun runCheck(edit: RecipeDraftEdit? = null): CheckedRecipeDraft? {
        val checked = repository.checkDraft(ownerScope, state.value.draft ?: return null, edit)

        mutableState.update { current ->
            val stored = current.stored ?: return@update current
            val headingYield = checked.headingYieldText.takeIf { !stored.isYieldTouched && it != stored.draft.yieldText }

            current.copy(
                // 確かめている間に打った文字は、そのまま残す。
                stored = stored.copy(
                    draft = stored.draft.copy(carried = checked.carried, yieldText = headingYield ?: stored.draft.yieldText),
                ),
                replacedCount = current.replacedCount + if (headingYield == null) 0 else 1,
                checked = checked,
            )
        }
        if (edit != null) keepLater()

        return checked
    }

    fun save() = saveAfter(confirmed = null)

    // 確認で「保存する」を選んだとき。
    fun confirmSave(confirmed: RecipeSaveConfirmation) = saveAfter(confirmed)

    fun cancelSave() = mutableState.update { it.copy(confirmation = null) }

    private fun saveAfter(confirmed: RecipeSaveConfirmation?) {
        if (state.value.isWorking || state.value.savedPublicId != null) return

        mutableState.update { it.copy(isSaving = true, confirmation = null, errorMessage = null) }
        viewModelScope.launch {
            try {
                if (confirmed == null) {
                    val problem = runCheck()?.problem
                    val stored = state.value.stored
                    val needsConsent = stored != null && stored.savedVisibility == RecipeVisibility.Private && stored.draft.visibility != RecipeVisibility.Private

                    if (problem != null || needsConsent) {
                        mutableState.update {
                            it.copy(errorMessage = problem, confirmation = RecipeSaveConfirmation.Publish.takeIf { problem == null })
                        }
                        return@launch
                    }
                }

                val draft = state.value.draft ?: return@launch

                when (repository.saveDraft(ownerScope, draft, overwrite = confirmed == RecipeSaveConfirmation.Overwrite)) {
                    RecipeDraftSaveResult.Saved -> {
                        keeping?.cancel()
                        repository.discardDraft(ownerScope, name)
                        mutableState.update { it.copy(savedPublicId = draft.publicId) }
                    }
                    RecipeDraftSaveResult.ChangedElsewhere -> mutableState.update { it.copy(confirmation = RecipeSaveConfirmation.Overwrite) }
                    RecipeDraftSaveResult.ParentChanged -> mutableState.update { it.copy(isParentChanged = true) }
                }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                mutableState.update { it.copy(errorMessage = "${recipeEditorData.messages.saveFailed}。${userMessageOf(error)}") }
            } finally {
                mutableState.update { it.copy(isSaving = false) }
            }
        }
    }
}
