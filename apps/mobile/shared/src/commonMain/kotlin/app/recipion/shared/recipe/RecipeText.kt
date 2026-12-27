package app.recipion.shared.recipe

import app.recipion.shared.config.recipeData

sealed interface RecipeTextPart {
    val text: String

    data class Plain(override val text: String) : RecipeTextPart

    data class Link(override val text: String, val publicId: String) : RecipeTextPart

    data class Missing(override val text: String) : RecipeTextPart
}

private val linkPattern by lazy { recipeData.link.pattern.regex }

// 長さは、文字の数（サロゲートペアは1つ）で数える。
private fun isValidLinkLabel(label: String): Boolean =
    label.isNotEmpty() && '\r' !in label && label.count { !it.isLowSurrogate() } <= recipeData.link.labelMaxLength

// 本文を、表示する文字に分ける。Web の describeRecipeText と同じ決まり。
fun recipeTextParts(text: String, linkViews: List<RecipeLinkView>): List<RecipeTextPart> = buildList {
    var position = 0

    for (match in linkPattern.findAll(text)) {
        val label = match.groupValues[1].trim()

        if (!isValidLinkLabel(label)) continue
        if (match.range.first > position) add(RecipeTextPart.Plain(text.substring(position, match.range.first)))

        val view = linkViews.find { it.label == label }
        val target = view?.target

        add(
            when {
                view == null -> RecipeTextPart.Plain(label)
                target == null -> RecipeTextPart.Missing(recipeData.link.missingText)
                else -> RecipeTextPart.Link(target.name, target.publicId)
            },
        )
        position = match.range.last + 1
    }

    if (position < text.length) add(RecipeTextPart.Plain(text.substring(position)))
}

// 括弧のない、ふつうの文字（読み上げなど）。
fun plainRecipeText(text: String, linkViews: List<RecipeLinkView>): String =
    recipeTextParts(text, linkViews).joinToString("") { it.text }
