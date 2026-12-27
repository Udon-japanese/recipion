package app.recipion.shared.recipe

import app.recipion.shared.config.recipeData
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import app.recipion.shared.api.gen.RecipeSummary as WireRecipeSummary

@Serializable
enum class RecipeVisibility(internal val id: String) {
    @SerialName("private")
    Private("private"),

    @SerialName("unlisted")
    Unlisted("unlisted"),

    @SerialName("public")
    Public("public"),
}

val RecipeVisibility.label: String get() = recipeData.visibilityLabels.getValue(this)

data class RecipeSummary(
    val publicId: String,
    val name: String,
    // できあがりの量（「4人分」など）。
    val yieldText: String,
    val visibility: RecipeVisibility,
    // 公開用のタグの ID。知らないもの（アプリより新しい語）も入る。
    val publicTags: List<String>,
    val personalTags: List<String>,
)

// 語の一覧にないタグは、名前が分からないので null。
internal fun publicRecipeTagLabel(id: String): String? = recipeData.publicTags.find { it.id == id }?.label

// レシピの画面に出す分（GET /api/v1/recipes/view）。材料が union で、生成器が型を作れないため、手で書く。
@Serializable
data class RecipeView(val recipe: Recipe, val isOwn: Boolean, val author: Author) {
    @Serializable
    data class Author(val name: String, val handle: String)
}

@Serializable
data class Recipe(
    val publicId: String,
    val name: String,
    val yieldText: String,
    val ingredients: List<RecipeIngredientNode>,
    val preparations: List<RecipeLine>,
    val instructions: List<RecipeLine>,
    val note: String,
    val sourceUrl: String?,
    val linkViews: List<RecipeLinkView>,
    val visibility: RecipeVisibility = RecipeVisibility.Private,
    // false は「この分量で作る」（量を変えない）。
    val scalable: Boolean = true,
    val publicTags: List<String> = emptyList(),
    val personalTags: List<String> = emptyList(),
) {
    val publicTagLabels: List<String> get() = publicTags.mapNotNull(::publicRecipeTagLabel)
}

@Serializable
sealed interface RecipeIngredientNode {
    val id: String
    val name: String
}

@Serializable
@SerialName("ingredient")
data class RecipeIngredient(
    override val id: String,
    override val name: String,
    val amountText: String?,
    val quantity: Double? = null,
    val unitLabel: String? = null,
    // 量を変えたときの増減のしかた（1 は、量に合わせて増減）。
    val scaleWeight: Double = 1.0,
) : RecipeIngredientNode

@Serializable
@SerialName("group")
data class RecipeIngredientGroup(
    override val id: String,
    override val name: String,
    val children: List<RecipeIngredient>,
) : RecipeIngredientNode

@Serializable
data class RecipeLine(val id: String, val text: String)

// 本文の [[ラベル]] が指すレシピ。target がないのは、削除されたか、見られないとき。
@Serializable
data class RecipeLinkView(val label: String, val target: Target?) {
    @Serializable
    data class Target(val publicId: String, val name: String)
}

// サーバーの応答には、アプリがまだ使わない欄もある。
private val wireJson = Json { ignoreUnknownKeys = true }

internal fun decodeRecipeSummaries(body: String): List<RecipeSummary> =
    wireJson.decodeFromString<List<WireRecipeSummary>>(body).map { wire ->
        RecipeSummary(
            publicId = wire.publicId,
            name = wire.name,
            yieldText = wire.yieldText,
            visibility = RecipeVisibility.entries.first { it.id == wire.visibility.value },
            publicTags = wire.publicTags,
            personalTags = wire.personalTags,
        )
    }

@Serializable
private data class WireHouseholdSize(val householdSize: Double?)

internal fun decodeHouseholdSize(body: String): Double? = wireJson.decodeFromString<WireHouseholdSize>(body).householdSize

// 見つからない・見られないレシピは、null。
internal fun decodeRecipeView(body: String): RecipeView? = wireJson.decodeFromString(body)
