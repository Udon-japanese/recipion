package app.recipion.shared.recipe

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.recipion.shared.api.userMessageOf
import app.recipion.shared.config.recipeData
import app.recipion.shared.shopping.OwnerScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonClassDiscriminator
import kotlin.coroutines.cancellation.CancellationException

// もとのレシピの変更を取り込む画面の文と選択肢（正本は Web の TS）。
@Serializable
data class ParentMergeData(val choices: List<Choice>, val messages: Messages) {
    @Serializable
    data class Choice(val value: ConflictChoice, val label: String)

    @Serializable
    data class Messages(
        val title: String,
        val sources: Sources,
        val conflict: Conflict,
        val openEditor: String,
        val dismiss: String,
        val chooseAll: String,
        val nothing: String,
        internal val comparedAgain: String,
        internal val dismissFailed: String,
    )

    @Serializable
    data class Sources(val parent: String, val mine: String)

    @Serializable
    data class Conflict(val title: String, val parent: String, val mine: String, val removed: String, val legend: String)
}

val parentMergeData: ParentMergeData get() = recipeData.parentMerge

// 両方で変わったところを、どちらにするか。
@Serializable
enum class ConflictChoice {
    @SerialName("parent")
    Parent,

    @SerialName("mine")
    Mine,

    @SerialName("both")
    Both,
}

// もとのレシピと比べた結果（GET /api/v1/recipes/parent-changes）。
@Serializable
data class ParentChanges(val lead: String, internal val compared: String, val sections: List<Section>) {
    @Serializable
    data class Section(val label: String, val blocks: List<ParentChangeBlock>) {
        internal val conflictCount: Int get() = blocks.count { it is ParentChangeBlock.Conflict }
    }
}

@OptIn(ExperimentalSerializationApi::class)
@Serializable
@JsonClassDiscriminator("kind")
sealed interface ParentChangeBlock {
    @Serializable
    @SerialName("ok")
    data class Lines(val source: Source, val lines: List<String>) : ParentChangeBlock

    @Serializable
    @SerialName("conflict")
    data class Conflict(val parent: List<String>, val mine: List<String>) : ParentChangeBlock

    @Serializable
    enum class Source {
        @SerialName("base")
        Base,

        @SerialName("parent")
        Parent,

        @SerialName("mine")
        Mine,
    }
}

@Serializable
data class ApplyParentChangesRequest(val publicId: String, val compared: String, val choices: List<List<ConflictChoice>>)

data class RecipeParentChangesUiState(
    val changes: ParentChanges? = null,
    // 部分ごとの、ぶつかりの順の選び方。選んでいなければ null。
    val choices: List<List<ConflictChoice?>> = emptyList(),
    val isWorking: Boolean = false,
    // 取り込める変更がない。
    val isNothing: Boolean = false,
    val notice: String? = null,
    val errorMessage: String? = null,
    // 取り込んだ結果を、エディタで開けるようになった。
    val isDraftReady: Boolean = false,
    val isDismissed: Boolean = false,
) {
    val isAllChosen: Boolean get() = choices.all { section -> section.all { it != null } }
}

// もとのレシピの変更を、どう取り込むかを選ぶ画面。
class RecipeParentChangesViewModel(
    private val ownerScope: OwnerScope.User,
    private val publicId: String,
    private val repository: RecipeRepository,
) : ViewModel() {
    private val mutableState = MutableStateFlow(RecipeParentChangesUiState())

    val state: StateFlow<RecipeParentChangesUiState> = mutableState.asStateFlow()

    // 画面を開いたとき。isChangedAgain は、取り込んだ結果を保存しようとしたら、もとのレシピがまた変わっていたとき。
    fun load(isChangedAgain: Boolean = false) {
        // 画面の向きを変えたときなどに、選んだものを消さない。
        if (state.value.changes == null) work("もとのレシピの変更を読み込めませんでした") { compare(isChangedAgain) }
    }

    private suspend fun compare(isChangedAgain: Boolean) {
        val changes = repository.parentChanges(ownerScope, publicId)

        mutableState.value = RecipeParentChangesUiState(
            changes = changes,
            choices = changes?.sections.orEmpty().map { section -> List(section.conflictCount) { null } },
            isWorking = true,
            isNothing = changes == null,
            notice = parentMergeData.messages.comparedAgain.takeIf { isChangedAgain && changes != null },
        )
    }

    fun choose(section: Int, conflict: Int, choice: ConflictChoice) = mutableState.update { current ->
        current.copy(
            choices = current.choices.mapIndexed { index, chosen ->
                if (index == section) chosen.mapIndexed { at, old -> if (at == conflict) choice else old } else chosen
            },
        )
    }

    fun openEditor() {
        val current = state.value
        val changes = current.changes ?: return

        if (!current.isAllChosen) return

        work(parentMergeData.messages.dismissFailed) {
            val request = ApplyParentChangesRequest(publicId, changes.compared, current.choices.map { it.filterNotNull() })

            if (repository.applyParentChanges(ownerScope, request)) {
                mutableState.update { it.copy(isDraftReady = true) }
            } else {
                compare(isChangedAgain = true)
            }
        }
    }

    fun dismiss() {
        val changes = state.value.changes ?: return

        work(parentMergeData.messages.dismissFailed) {
            if (repository.dismissParentChanges(ownerScope, publicId, changes.compared)) {
                mutableState.update { it.copy(isDismissed = true) }
            } else {
                compare(isChangedAgain = true)
            }
        }
    }

    private fun work(failure: String, block: suspend () -> Unit) {
        if (state.value.isWorking) return

        mutableState.update { it.copy(isWorking = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                block()
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                mutableState.update { it.copy(errorMessage = "$failure。${userMessageOf(error)}") }
            } finally {
                mutableState.update { it.copy(isWorking = false) }
            }
        }
    }
}
