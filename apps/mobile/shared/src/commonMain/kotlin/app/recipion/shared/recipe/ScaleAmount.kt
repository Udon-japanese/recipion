package app.recipion.shared.recipe

import app.recipion.shared.config.recipeData
import app.recipion.shared.ingredient.AmountRange
import app.recipion.shared.ingredient.amountSupplement
import app.recipion.shared.ingredient.parseAlternateAmount
import app.recipion.shared.ingredient.parseAmountRange
import app.recipion.shared.quantity.MeasureKind
import app.recipion.shared.quantity.findMeasureUnit
import app.recipion.shared.quantity.formatAmounts
import app.recipion.shared.quantity.formatQuantity
import app.recipion.shared.quantity.round6
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max

// JS の Math.round と同じ（.5 は大きい方へ）。
private fun roundToStep(value: Double, step: Double): Double = floor(value / step + 0.5) * step

// 単位に合わせて丸める（0 にはしない。いちばん小さい刻みにする）。
private fun roundScaledQuantity(value: Double, unitLabel: String?): Double {
    val unit = unitLabel?.lowercase()
    val units = recipeData.scaledAmountUnits

    return when {
        unit in units.smallDecimal -> if (value >= 10) floor(value + 0.5) else max(0.1, floor(value * 10 + 0.5) / 10)
        unit in units.largeDecimal -> max(0.01, floor(value * 100 + 0.5) / 100)
        unit in units.count -> roundToStep(value, 0.5).takeIf { it > 0 } ?: 0.25
        // 大さじ・小さじ・カップ、そのほか。
        value < 0.25 -> max(0.125, roundToStep(value, 0.125))
        else -> roundToStep(value, 0.25)
    }
}

// 丸めた分量の表記。丸めで値が変わったときは「約」を付ける。範囲は、両端を渡す。
private fun describeScaledAmounts(quantities: List<Double>, unitLabel: String?): String {
    val rounded = quantities.map { roundScaledQuantity(it, unitLabel) }
    val prefix = if (quantities.zip(rounded).any { (value, result) -> abs(value - result) > 1e-6 }) "約" else ""
    val allowFractions = findMeasureUnit(unitLabel)?.kind != MeasureKind.Weight
    val display = formatAmounts(rounded, unitLabel, grouping = false) {
        formatQuantity(it, allowFractions, grouping = false).replaceFirst(" ", "と")
    }
    val text = display.texts.joinToString("~")
    val unit = display.unitLabel ?: ""

    return prefix + if (unit in recipeData.leadingUnits) unit + text else text + unit
}

private fun AmountRange.ends(): List<Double> = listOf(min, max)

// 量を変えたときの割合に、材料ごとの増減のしかたを掛ける（重み 1 は量に合わせて増減、0 は固定）。
internal fun weightedRatio(ratio: Double, weight: Double): Double = 1 + weight * (ratio - 1)

private const val NORMAL_WEIGHT = 1.0

// 量を変えているときに添える、通常でない増減のしかた（「やや控えめ」など）。
fun RecipeIngredient.scaleNote(ratio: Double): String? =
    if (ratio == 1.0 || scaleWeight == NORMAL_WEIGHT) null else recipeData.scaleWeights.find { it.weight == scaleWeight }?.label

// 分量のあとの括弧。言い換え（「1枚(250g)」の「(250g)」）は同じ割合で掛け、ほかの補足（「(木綿)」）は、そのまま。
private fun scaledSupplement(amountText: String, ratio: Double): String {
    val supplement = amountSupplement(amountText) ?: return ""
    val alternate = parseAlternateAmount(amountText) ?: return supplement
    val quantities = alternate.quantity?.let(::listOf) ?: alternate.range?.ends() ?: return supplement

    return "(${describeScaledAmounts(quantities.map { round6(it * ratio) }, alternate.unitLabel)})"
}

// 材料の行に出す分量。割合が1のとき・数量にできない分量（少々）は、原文のまま。Web の scaleIngredientAmountText と同じ決まり。
fun RecipeIngredient.scaledAmountText(baseRatio: Double): String? {
    val ratio = weightedRatio(baseRatio, scaleWeight)

    if (ratio == 1.0 || amountText == null) return amountText

    val quantities = quantity?.let(::listOf) ?: parseAmountRange(amountText)?.ends() ?: return amountText

    return describeScaledAmounts(quantities.map { it * ratio }, unitLabel) + scaledSupplement(amountText, ratio)
}
