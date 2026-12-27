package app.recipion.shared.recipe

import app.recipion.shared.config.recipeData
import app.recipion.shared.quantity.formatQuantity
import app.recipion.shared.quantity.parseQuantityInput
import app.recipion.shared.text.normalizeNfkc
import app.recipion.shared.text.toFixedString

// できあがりの量（「4人分」「18cmのパウンド型1台」）を、増減する数と、その前後の文字に分けたもの。
data class RecipeYield(val prefix: String, val quantity: Double, val suffix: String)

private val rules get() = recipeData.`yield`

private fun parseNumber(text: String): Double {
    val numbers = text.split("/").map { it.toDouble() }

    return if (numbers.size == 2) numbers[0] / numbers[1] else numbers[0]
}

// 最後の数（型の大きさなどの寸法は除く）を読む。数がない・範囲・0 のときは null（増減しない）。Web の recipe-yield.ts と同じ決まり。
internal fun parseRecipeYield(text: String): RecipeYield? {
    val normalized = normalizeNfkc(text).trim()
    val match = rules.patterns.number.regex.findAll(normalized).lastOrNull {
        !rules.patterns.dimensionAfter.regex.containsMatchIn(normalized.substring(it.range.last + 1)) &&
            !rules.patterns.dimensionBefore.regex.containsMatchIn(normalized.substring(0, it.range.first))
    } ?: return null
    val prefix = normalized.substring(0, match.range.first)
    val quantity = parseNumber(match.value)

    if (rules.patterns.rangeBefore.regex.containsMatchIn(prefix) || !quantity.isFinite() || quantity <= 0) return null

    return RecipeYield(prefix, quantity, normalized.substring(match.range.last + 1))
}

internal fun toFixed(value: Double, digits: Int): Double = toFixedString(value, digits).toDouble()

// 「1.5」→「1と1/2」。
internal fun formatRecipeQuantity(quantity: Double): String = formatQuantity(quantity, grouping = false).replaceFirst(" ", "と")

// 割合を掛けた、できあがりの量。数のない量（作りやすい分量）は「〜の2倍」。
internal fun scaleRecipeYieldText(text: String, ratio: Double): String {
    if (ratio == 1.0) return text

    val recipeYield = parseRecipeYield(text) ?: return "${text}の${formatRecipeQuantity(toFixed(ratio, 2))}倍"

    return recipeYield.prefix + formatRecipeQuantity(toFixed(recipeYield.quantity * ratio, 2)) + recipeYield.suffix
}

// 見る人が打った、できあがりの数。0 以下・上限を超える・読めないときは null。
internal fun parseWantedYieldInput(text: String): Double? = parseQuantityInput(text)?.takeIf { it > 0 && it <= rules.maxWanted }

// 単位の比べ方：最後の「分」は比べない（「2人分」と「2人」、「12個分」と「12個」）。
internal fun normalizeYieldUnit(unit: String): String = normalizeNfkc(unit).trim().removeSuffix("分")

// うちの人数を使うレシピか（できあがりの単位が「人分」）。
private fun RecipeYield.usesHouseholdSize(): Boolean = normalizeYieldUnit(suffix) == "人"

// 見せるできあがりの数（null は、レシピの量のまま）。自分で選んだ数 → うちの人数（「人分」のレシピだけ）→ レシピの量。
internal fun resolveWantedYield(yieldText: String, scalable: Boolean, chosen: Double?, householdSize: Double?): Double? = when {
    !scalable -> null
    chosen != null -> chosen
    else -> householdSize?.takeIf { parseRecipeYield(yieldText)?.usesHouseholdSize() == true }
}

// 材料の見出しの横の「− 3人分 ＋」。
data class YieldControl(
    val recipeYield: RecipeYield,
    // 見せている数。
    val current: Double,
) {
    val quantityText: String get() = formatRecipeQuantity(toFixed(current, 2))
    val isChanged: Boolean get() = current != recipeYield.quantity
    val ratio: Double get() = current / recipeYield.quantity

    // 1ずつ変えた数。1より小さく・上限より大きくなるときは null。
    fun step(delta: Int): Double? = toFixed(current + delta, 3).takeIf { it >= 1 && it <= rules.maxWanted }
}
