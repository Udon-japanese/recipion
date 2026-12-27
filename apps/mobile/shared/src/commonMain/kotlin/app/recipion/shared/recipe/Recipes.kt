package app.recipion.shared.recipe

import app.recipion.shared.api.gen.MakeableRecipe
import app.recipion.shared.api.gen.PublicRecipePage
import app.recipion.shared.api.gen.RecipeCookPage
import app.recipion.shared.api.gen.RecipeCookPlan
import app.recipion.shared.api.gen.RecipeCookStats
import app.recipion.shared.api.gen.RecipeShoppingPlan
import app.recipion.shared.config.recipeData
import app.recipion.shared.inventory.japanDateOf
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonClassDiscriminator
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
    // 登録した日時（ISO 8601）。
    val createdAt: String,
)

// 語の一覧にないタグは、名前が分からないので null。
internal fun publicRecipeTagLabel(id: String): String? = recipeData.publicTags.find { it.id == id }?.label

// レシピの画面に出す分（GET /api/v1/recipes/view）。材料が union で、生成器が型を作れないため、手で書く。
@Serializable
data class RecipeView(
    val recipe: Recipe,
    val isOwn: Boolean,
    val author: Author,
    val dates: RecipeDates,
    val parent: RecipeParent? = null,
) {
    @Serializable
    data class Author(val name: String, val handle: String)
}

// 日時は ISO 8601。publishedAt は、公開した日時（非公開なら null）。
@Serializable
data class RecipeDates(val createdAt: String, val publishedAt: String?, val updatedAt: String) {
    // 画面に出す日付（「公開：2026年11月5日」）。更新は、その日より後の日に保存し直したときだけ。Web の describeRecipeDates と同じ決まり。
    val labels: List<String>
        get() {
            val base = publishedAt ?: createdAt

            return listOfNotNull(
                "${if (publishedAt == null) "登録" else "公開"}：${formatRecipeDate(base)}",
                "更新：${formatRecipeDate(updatedAt)}".takeIf { japanDateOf(updatedAt) > japanDateOf(base) },
            )
        }
}

internal fun formatRecipeDate(timestamp: String): String = formatJapaneseDate(japanDateOf(timestamp))

// 日付（YYYY-MM-DD）を「2026年11月5日」にする。
internal fun formatJapaneseDate(date: String): String {
    val (year, month, day) = date.split('-').map { it.toInt() }

    return "${year}年${month}月${day}日"
}

// もとにしたレシピの、見る人にとっての様子。
@OptIn(ExperimentalSerializationApi::class)
@Serializable
@JsonClassDiscriminator("status")
sealed interface RecipeParent {
    // authorName は、見る人自身のレシピなら null。
    @Serializable
    @SerialName("visible")
    data class Visible(
        val publicId: String,
        val name: String,
        val authorName: String?,
        val changedSections: List<String> = emptyList(),
    ) : RecipeParent {
        // 写したあとに変わった部分（「材料・作り方」）。なければ null。
        val changedLabel: String?
            get() = changedSections.mapNotNull { recipeData.snapshotSectionLabels[it] }.joinToString("・").ifEmpty { null }
    }

    // 削除されたか、見られない。
    @Serializable
    @SerialName("missing")
    data object Missing : RecipeParent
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
    // 作り置き（「つくった！」で、できあがりを在庫に入れるかの初期値）。
    val stocksWhenMade: Boolean = false,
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
            createdAt = wire.createdAt,
        )
    }

@Serializable
private data class WireHouseholdSize(val householdSize: Double?)

internal fun decodeHouseholdSize(body: String): Double? = wireJson.decodeFromString<WireHouseholdSize>(body).householdSize

internal fun decodeRecipeCookPlan(body: String): RecipeCookPlan = wireJson.decodeFromString(body)

internal fun decodeCheckedRecipeDraft(body: String): CheckedRecipeDraft = wireJson.decodeFromString(body)

internal fun decodePublicRecipePage(body: String): PublicRecipePage = wireJson.decodeFromString(body)

internal fun decodeLinkableUsers(body: String): List<LinkableUser> = wireJson.decodeFromString(body)

internal fun decodeOtherRecipes(body: String): List<OtherRecipeTarget> = wireJson.decodeFromString(body)

internal fun decodeRecipeCookPage(body: String): RecipeCookPage = wireJson.decodeFromString(body)

// 公開 ID → 行に付ける印。
internal fun decodeMakeableRecipes(body: String): Map<String, String?> =
    wireJson.decodeFromString<List<MakeableRecipe>>(body).associate { it.publicId to it.label }

// 見られないレシピは、null。
internal fun decodeRecipeCookStats(body: String): RecipeCookStats? = wireJson.decodeFromString(body)

internal fun decodeRecipeShoppingPlan(body: String): RecipeShoppingPlan = wireJson.decodeFromString(body)

internal fun decodeLinkedRecipes(body: String): Map<String, Recipe> = wireJson.decodeFromString(body)

// 見つからない・見られないレシピは、null。
internal fun decodeRecipeView(body: String): RecipeView? = wireJson.decodeFromString(body)
