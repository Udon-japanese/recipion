package app.recipion.shared.recipe

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.recipion.shared.api.userMessageOf
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.milliseconds

// 打つのが止まってから、人を探すまで。
private val SEARCH_DELAY = 250.milliseconds

data class RecipeLinkLookupState(
    val users: List<LinkableUser> = emptyList(),
    // ハンドル → その人の全体公開のレシピ。
    val recipes: Map<String, List<OtherRecipeTarget>> = emptyMap(),
    // 候補がないときに出す理由。[[@ を打っていなければ null。
    val notice: String? = null,
)

// 本文の [[@ で選ぶ、ほかの人とそのレシピを取ってくる。
class RecipeLinkLookupViewModel(private val repository: RecipeRepository) : ViewModel() {
    private val mutableState = MutableStateFlow(RecipeLinkLookupState())

    val state: StateFlow<RecipeLinkLookupState> = mutableState.asStateFlow()

    private var asked: OtherLinkQuery? = null
    private var asking: Job? = null

    // 打った文字が変わるたびに呼ぶ。
    fun ask(query: OtherLinkQuery?) {
        // 人を選んだあとは、料理名を打っても聞き直さない（絞るのは端末）。
        val question = if (query is OtherLinkQuery.Recipes) query.copy(query = "") else query

        if (question == asked) return

        asked = question
        asking?.cancel()

        val texts = recipeEditorData.messages.otherLinks

        when (question) {
            null -> mutableState.update { it.copy(notice = null) }
            is OtherLinkQuery.Users -> ask(texts.searchingUsers, texts.noUsers, texts.usersFailed) {
                delay(SEARCH_DELAY)
                val users = repository.linkableUsers(question.query)

                mutableState.update { it.copy(users = users) }
            }
            is OtherLinkQuery.Recipes -> ask(texts.loadingRecipes, texts.noRecipes, texts.recipesFailed) {
                val recipes = repository.userRecipes(question.handle)

                mutableState.update { it.copy(recipes = it.recipes + (question.handle to recipes)) }
            }
        }
    }

    private fun ask(loading: String, none: String, failed: String, load: suspend () -> Unit) {
        mutableState.update { it.copy(notice = loading) }
        asking = viewModelScope.launch {
            val notice = try {
                load()
                none
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                // 次に文字を打ったときに、もう一度聞く。
                asked = null
                "$failed${userMessageOf(error)}"
            }

            mutableState.update { it.copy(notice = notice) }
        }
    }
}
