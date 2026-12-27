package app.recipion.shared.recipe

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.recipion.shared.api.FailureKind
import app.recipion.shared.api.failureKindOf
import app.recipion.shared.api.gen.RecipeCookEntry
import app.recipion.shared.api.gen.RecipeCookPage
import app.recipion.shared.api.userMessageOf
import app.recipion.shared.inventory.daysBetween
import app.recipion.shared.inventory.japanDateOf
import app.recipion.shared.shopping.OwnerScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

// 同じ日（日本時間）につくったもの。label は「2026年11月5日（木）」。
data class RecipeCookDay(val label: String, val entries: List<RecipeCookEntry>)

internal fun groupCooksByDay(entries: List<RecipeCookEntry>): List<RecipeCookDay> =
    entries.groupBy { japanDateOf(it.cookedAt) }.map { (date, cooks) -> RecipeCookDay(cookDayLabel(date), cooks) }

// 1970年1月1日は木曜日。
private fun cookDayLabel(date: String): String =
    "${formatJapaneseDate(date)}（${"木金土日月火水"[daysBetween("1970-01-01", date).mod(7)]}）"

data class RecipeCookLogUiState(
    // 読み込めるまで null。
    val entries: List<RecipeCookEntry>? = null,
    internal val nextCursor: String? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
) {
    val days: List<RecipeCookDay> = groupCooksByDay(entries.orEmpty())
    val hasMore: Boolean get() = nextCursor != null
}

// つくった記録（新しい順）。
class RecipeCookLogViewModel(private val ownerScope: OwnerScope.User, private val repository: RecipeRepository) : ViewModel() {
    private val mutableState = MutableStateFlow(RecipeCookLogUiState())

    val state: StateFlow<RecipeCookLogUiState> = mutableState.asStateFlow()

    private var loading: Job? = null

    // 初めのページだけを読み直す。レシピを見て戻ったときに位置が変わらないよう、続きで読んだ分は残す。
    fun refresh() = load(cursor = null) { page, current ->
        val rest = page.propertyEntries.lastOrNull()?.let { last ->
            current.entries.orEmpty().dropWhile { it.id != last.id }.drop(1)
        }.orEmpty()

        current.copy(entries = page.propertyEntries + rest, nextCursor = if (rest.isEmpty()) page.nextCursor else current.nextCursor)
    }

    fun loadMore() {
        load(cursor = state.value.nextCursor ?: return) { page, current ->
            val known = current.entries.orEmpty()

            current.copy(entries = (known + page.propertyEntries).distinctBy { it.id }, nextCursor = page.nextCursor)
        }
    }

    private fun load(cursor: String?, add: (RecipeCookPage, RecipeCookLogUiState) -> RecipeCookLogUiState) {
        if (loading?.isActive == true) return

        mutableState.update { it.copy(isLoading = true, errorMessage = null) }
        loading = viewModelScope.launch {
            try {
                val page = repository.cooks(ownerScope, cursor)

                mutableState.update { add(page, it) }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                if (failureKindOf(error) == FailureKind.Account) mutableState.update { RecipeCookLogUiState() }
                mutableState.update { it.copy(errorMessage = "つくった記録を読み込めませんでした。${userMessageOf(error)}") }
            } finally {
                mutableState.update { it.copy(isLoading = false) }
            }
        }
    }
}
