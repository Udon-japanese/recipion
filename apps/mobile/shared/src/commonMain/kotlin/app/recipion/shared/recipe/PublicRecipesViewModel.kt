package app.recipion.shared.recipe

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.recipion.shared.api.FailureKind
import app.recipion.shared.api.failureKindOf
import app.recipion.shared.api.gen.IngredientPreview
import app.recipion.shared.api.gen.PublicRecipeSummary
import app.recipion.shared.api.userMessageOf
import app.recipion.shared.config.recipeData
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

// 公開用のタグの、分類ごとの一覧。
data class PublicTagCategory(val label: String, val tags: List<RecipeTagFilter.Public>)

val publicTagCategories: List<PublicTagCategory> by lazy {
    recipeData.publicTagCategories.map { category ->
        PublicTagCategory(category.label, category.tags.map { RecipeTagFilter.Public(it.id, it.label) })
    }
}

val maxPublicSearchTags: Int get() = recipeData.maxSearchTags

data class PublicRecipeSearch(val query: String = "", val tags: List<RecipeTagFilter.Public> = emptyList())

data class PublicRecipesUiState(
    // 欄に打っている文字（「探す」を押すまで、探さない）。
    val typedQuery: String = "",
    // いま見せている条件。
    val search: PublicRecipeSearch = PublicRecipeSearch(),
    // 読み込めるまで null。
    val recipes: List<PublicRecipeSummary>? = null,
    internal val nextCursor: String? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
) {
    val hasMore: Boolean get() = nextCursor != null

    // 1件もないときの文。
    val emptyMessage: String
        get() = with(recipeData.listMessages) {
            when {
                search.query.isNotEmpty() -> noQueryMatch.replace("{query}", search.query)
                search.tags.isEmpty() -> noPublicRecipe
                else -> noTagMatch
            }
        }
}

// 材料のちょい見せ（「豚こま・キャベツ・卵・醤油 ほか3品」）。材料がなければ null。
fun IngredientPreview.label(): String? {
    val shown = names.joinToString("・").ifEmpty { return null }
    val rest = total.toInt() - names.size

    return if (rest > 0) {
        recipeData.listMessages.moreIngredients.replace("{names}", shown).replace("{count}", "$rest")
    } else {
        shown
    }
}

// 知らないタグ（アプリより新しい語）は、出さない。
fun PublicRecipeSummary.tagLabels(): List<String> = publicTags.mapNotNull(::publicRecipeTagLabel)

// みんなのレシピ（全体公開）の検索。
class PublicRecipesViewModel(private val repository: RecipeRepository) : ViewModel() {
    private val mutableState = MutableStateFlow(PublicRecipesUiState())

    val state: StateFlow<PublicRecipesUiState> = mutableState.asStateFlow()

    private var loading: Job? = null

    // 失敗した読み込みの、続きの位置（初めからなら null）。
    private var failedCursor: String? = null

    // 画面を開いたとき。検索は回数に上限があるので、読めているものは読み直さない。
    fun start() {
        if (state.value.recipes == null) reload()
    }

    fun reload() = load(state.value.search, cursor = null)

    fun type(query: String) = mutableState.update { it.copy(typedQuery = query.take(recipeData.search.maxQueryLength)) }

    fun submit() = load(state.value.search.copy(query = state.value.typedQuery.trim()), cursor = null)

    fun chooseTags(tags: Set<RecipeTagFilter.Public>) {
        val sorted = publicTagCategories.flatMap { it.tags }.filter { it in tags }.take(maxPublicSearchTags)

        load(state.value.search.copy(tags = sorted), cursor = null)
    }

    fun loadMore() {
        val current = state.value

        if (!current.isLoading) load(current.search, current.nextCursor ?: return)
    }

    // 失敗した読み込み（初めから・続き）を、やり直す。
    fun retry() = load(state.value.search, failedCursor)

    // cursor がなければ、初めから探す。前の検索の途中なら、やめて探し直す。
    private fun load(search: PublicRecipeSearch, cursor: String?) {
        loading?.cancel()
        mutableState.update {
            // 条件を変えたら、前の条件の結果を見せない。
            val shown = if (search == it.search) it else it.copy(search = search, recipes = null, nextCursor = null)

            shown.copy(isLoading = true, errorMessage = null)
        }
        loading = viewModelScope.launch {
            try {
                val page = repository.searchPublic(search, cursor)

                mutableState.update {
                    val known = if (cursor == null) emptyList() else it.recipes.orEmpty()

                    it.copy(recipes = (known + page.recipes).distinctBy { recipe -> recipe.publicId }, nextCursor = page.nextCursor, isLoading = false)
                }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                failedCursor = cursor
                if (failureKindOf(error) == FailureKind.Account) mutableState.update { it.copy(recipes = null, nextCursor = null) }
                mutableState.update { it.copy(isLoading = false, errorMessage = "レシピを読み込めませんでした。${userMessageOf(error)}") }
            }
        }
    }
}
