package app.recipion.shared.recipe

import app.recipion.shared.config.recipeData
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.io.encoding.Base64
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * エディタの下書き。文章を材料や作り方に分けるのは、サーバー（POST /api/v1/recipes/draft/check と save）。
 * carried は、サーバーが使う覚え書き。中身を見ずに、受け取ったものをそのまま返す。
 */
@Serializable
data class RecipeDraft(
    val publicId: String,
    // 編集を開いたときの版。新しいレシピは null。
    val revision: String?,
    val name: String,
    val yieldText: String,
    val sourceUrl: String,
    val text: String,
    val visibility: RecipeVisibility,
    val stocksWhenMade: Boolean,
    val scalable: Boolean,
    val publicTags: List<String>,
    val personalTags: List<String>,
    val linkViews: List<RecipeLinkView>,
    // 画面の上に出す知らせ（もとにしたレシピ・取り込んだ変更）。
    val notice: String?,
    val carried: String,
)

@OptIn(ExperimentalUuidApi::class)
internal fun createRecipePublicId(): String =
    Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(Uuid.random().toByteArray())

internal fun newRecipeDraft(householdSize: Double?, publicId: String): RecipeDraft = RecipeDraft(
    publicId = publicId,
    revision = null,
    name = "",
    yieldText = with(recipeData.editor.newYieldTexts) {
        householdSize?.let { household.replace("{count}", "${it.toInt()}") } ?: default
    },
    sourceUrl = "",
    text = recipeData.editor.templateText,
    visibility = RecipeVisibility.Private,
    stocksWhenMade = false,
    scalable = true,
    publicTags = emptyList(),
    personalTags = emptyList(),
    linkViews = emptyList(),
    notice = null,
    carried = "",
)

// 保存前の確認。
@Serializable
data class CheckedRecipeDraft(
    internal val carried: String,
    val recipe: Recipe,
    // 「材料にする」ができるグループの ID。
    val convertibleGroupIds: List<String>,
    // 種類を決められず、保存されない文章。
    val unclassifiedBlocks: List<String>,
    // 見出しの「材料（4人分）」から読んだ、できあがりの量。
    val headingYieldText: String?,
    // 保存できない理由。
    val problem: String?,
)

// 保存前の確認での手直し。weight が null なら、グループと推定された行を、材料として読む。
@Serializable
data class RecipeDraftEdit(val nodeId: String, val weight: Double?)

@Serializable
data class RecipeDraftCheckRequest(val draft: RecipeDraft, val edit: RecipeDraftEdit?)

@Serializable
data class RecipeDraftSaveRequest(val draft: RecipeDraft, val overwrite: Boolean)

// 何を書くか。recipeId は、直すレシピ・もとにするレシピの公開 ID（New は空）。
enum class RecipeEditorKind {
    New,
    Edit,

    // このレシピをもとに作る。
    Fork,

    // もとのレシピの変更を取り込んだ結果。下書きは、取り込む画面が端末に残したもの。
    Merge,
}

// 端末に残すときの名前。
internal fun draftName(kind: RecipeEditorKind, recipeId: String): String = "${kind.name}:$recipeId"

@Serializable
internal enum class RecipeDraftSaveResult {
    @SerialName("saved")
    Saved,

    @SerialName("changed-elsewhere")
    ChangedElsewhere,

    // 取り込んだもとのレシピが、また変わっていた。
    @SerialName("parent-changed")
    ParentChanged,
}

@Serializable
internal data class RecipeDraftSaveResponse(val result: RecipeDraftSaveResult)

// 端末に残す書きかけ。
@Serializable
data class StoredRecipeDraft(
    val draft: RecipeDraft,
    // 保存済みの公開範囲（公開の確認を出すかに使う）。
    val savedVisibility: RecipeVisibility,
    // できあがりの量を、自分で入れたか（まだなら、見出しから読んだ量を入れる）。
    val isYieldTouched: Boolean,
)
