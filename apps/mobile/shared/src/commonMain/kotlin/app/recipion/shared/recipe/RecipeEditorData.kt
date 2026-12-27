package app.recipion.shared.recipe

import app.recipion.shared.config.Pattern
import app.recipion.shared.config.recipeData
import kotlinx.serialization.SerialName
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
    // 本文の書き方の案内。
    val tips: String,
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
        val otherLinks: OtherLinks,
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

    // 本文の [[@ で、候補がないときの理由。
    @Serializable
    data class OtherLinks(
        val searchingUsers: String,
        val noUsers: String,
        val usersFailed: String,
        val loadingRecipes: String,
        val noRecipes: String,
        val recipesFailed: String,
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

// 本文の補完の決まり（正本は Web の get-recipe-text-completions.ts と split-recipe-sections.ts）。
@Serializable
internal data class RecipeCompletionRules(
    val maxItems: Int,
    val symbols: List<SymbolReading>,
    val minSymbolReadingLength: Int,
    val maxSymbolReadingLength: Int,
    val headings: List<Heading>,
    val headingOpener: Pattern,
    val headingRest: Pattern,
    val bullet: Pattern,
    val groupMark: Pattern,
    val nameBreak: Pattern,
    val segmentBreak: Pattern,
    val maxSegmentLength: Int,
    val minRecipeNameLength: Int,
    val groupEnd: Pattern,
    val heading: HeadingLine,
) {
    @Serializable
    data class SymbolReading(val symbol: String, val readings: List<String>)

    @Serializable
    data class Heading(val kind: RecipeSection, val label: String, val insert: String)

    // 見出しの行。keywords は、見出しの言葉 → 部分。
    @Serializable
    data class HeadingLine(val pattern: Pattern, val keywords: Map<String, RecipeSection>)
}

@Serializable
internal enum class RecipeSection {
    @SerialName("ingredients")
    Ingredients,

    @SerialName("preparations")
    Preparations,

    @SerialName("instructions")
    Instructions,

    @SerialName("note")
    Note,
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
