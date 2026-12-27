package app.recipion.shared.report

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.recipion.shared.config.reportData
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlin.coroutines.cancellation.CancellationException

private const val CREATED = "created"

@Serializable
data class ReportForm(
    val title: String,
    val legend: String,
    val reasons: List<Reason>,
    val initialReason: String,
    val detailMaxLength: Int,
    // サーバーの結果ごとの文。
    internal val resultMessages: Map<String, String>,
) {
    @Serializable
    data class Reason(val value: String, val label: String)
}

// 通報するもの。
sealed interface ReportTarget {
    val form: ReportForm

    data class Recipe(val publicId: String) : ReportTarget {
        override val form get() = reportData.recipe
    }

    data class UserName(val handle: String) : ReportTarget {
        override val form get() = reportData.userName
    }
}

// 戻り値は、サーバーの結果（POST /api/v1/reports/recipes・/users の result）。
fun interface ReportRemote {
    suspend fun report(target: ReportTarget, reason: String, detail: String): String
}

data class ReportUiState(
    // null は、フォームを開いていないとき。
    val target: ReportTarget? = null,
    val reason: String = "",
    val detail: String = "",
    val isSending: Boolean = false,
    val isDone: Boolean = false,
    val message: String? = null,
)

class ReportViewModel(private val remote: ReportRemote) : ViewModel() {
    private val mutableState = MutableStateFlow(ReportUiState())

    val state: StateFlow<ReportUiState> = mutableState.asStateFlow()

    fun open(target: ReportTarget) {
        mutableState.value = ReportUiState(target, reason = target.form.initialReason)
    }

    fun close() {
        mutableState.value = ReportUiState()
    }

    fun chooseReason(reason: String) = mutableState.update { it.copy(reason = reason) }

    fun writeDetail(detail: String) = mutableState.update { it.copy(detail = detail.take(it.target?.form?.detailMaxLength ?: 0)) }

    fun send() {
        val current = state.value
        val target = current.target ?: return

        if (current.isSending || current.isDone) return

        mutableState.update { it.copy(isSending = true, message = null) }
        viewModelScope.launch {
            val result = try {
                remote.report(target, current.reason, current.detail.trim())
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                null
            }

            // 送っている間に閉じて、別の通報を開いていたら、触らない。
            mutableState.update {
                if (it.target != target) {
                    it
                } else {
                    it.copy(
                        isSending = false,
                        isDone = result == CREATED,
                        message = target.form.resultMessages[result] ?: reportData.failedMessage,
                    )
                }
            }
        }
    }
}
