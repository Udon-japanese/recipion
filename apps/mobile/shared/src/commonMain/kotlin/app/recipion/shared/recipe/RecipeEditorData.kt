package app.recipion.shared.recipe

import app.recipion.shared.config.recipeData
import kotlinx.serialization.Serializable

// エディタの初めの内容・上限・文（正本は Web の TS）。
@Serializable
data class RecipeEditorData(
    // 新しいレシピの、見出しだけの文章。
    internal val templateText: String,
    internal val newYieldTexts: NewYieldTexts,
    val tagLimits: TagLimits,
    internal val personalTagMessages: PersonalTagMessages,
    val messages: Messages,
) {
    @Serializable
    data class NewYieldTexts(val default: String, val household: String)

    @Serializable
    data class TagLimits(val maxPublicTags: Int, val maxPersonalTags: Int, val personalTagMaxLength: Int)

    @Serializable
    data class PersonalTagMessages(val empty: String, val tooLong: String, val duplicate: String, val tooMany: String)

    @Serializable
    data class Messages(
        val saveFailed: String,
        val headingHint: String,
        val noIngredients: String,
        val unclassifiedTitle: String,
        val unclassifiedHint: String,
        val visibilityHints: Map<RecipeVisibility, String>,
        val sourceUrlBlocksPublishing: String,
        val unlistedHint: String,
        val stocksWhenMade: LabelWithHint,
        val fixedAmount: LabelWithHint,
        val publicTagsHint: String,
        val personalTagsHint: String,
        val publishNotes: PublishNotes,
        val publish: Publish,
        val overwrite: Overwrite,
    )

    @Serializable
    data class LabelWithHint(val label: String, val hint: String)

    @Serializable
    data class PublishNotes(val ownWords: String, val profile: String, val moderation: String) {
        val text: String get() = "$ownWords$profile。$moderation。"
    }

    @Serializable
    data class Publish(val title: String, val confirm: String)

    @Serializable
    data class Overwrite(val title: String, val body: String, val confirm: String)
}

val recipeEditorData: RecipeEditorData get() = recipeData.editor

// 量を変えたときの増減のしかたの選択肢。
data class ScaleWeightOption(val weight: Double, val label: String)

val scaleWeightOptions: List<ScaleWeightOption> by lazy { recipeData.scaleWeights.map { ScaleWeightOption(it.weight, it.label) } }

sealed interface PersonalTagResult {
    data class Added(val tags: List<String>) : PersonalTagResult

    data class Rejected(val message: String) : PersonalTagResult
}

// 個人用のタグを足す。Web の addPersonalRecipeTag と同じ決まり。
fun addPersonalTag(tags: List<String>, text: String): PersonalTagResult {
    val tag = text.trim()
    val (limits, messages) = with(recipeEditorData) { tagLimits to personalTagMessages }
    val problem = when {
        tag.isEmpty() -> messages.empty
        tag.count { !it.isLowSurrogate() } > limits.personalTagMaxLength -> messages.tooLong
        tag in tags -> messages.duplicate
        tags.size >= limits.maxPersonalTags -> messages.tooMany
        else -> null
    }

    return if (problem == null) PersonalTagResult.Added(tags + tag) else PersonalTagResult.Rejected(problem)
}
