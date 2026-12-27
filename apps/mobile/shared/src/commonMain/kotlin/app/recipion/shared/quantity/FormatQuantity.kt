package app.recipion.shared.quantity

import app.recipion.shared.config.quantityData
import app.recipion.shared.shopping.StockUnitCode
import app.recipion.shared.text.toFixedString
import kotlin.math.abs
import kotlin.math.floor

// 1/3 は、0.333333 で保存されるため、近い分数に戻す（許す誤差）。
private const val TOLERANCE = 0.0001

// Web の Intl.NumberFormat("ja-JP") と同じ書き方。
private fun formatDecimal(value: Double, maximumFractionDigits: Int, grouping: Boolean): String {
    if (value.isNaN()) return "NaN"
    if (value.isInfinite()) return if (value > 0) "∞" else "-∞"

    val fixed = toFixedString(abs(value), maximumFractionDigits)
    val integerPart = fixed.substringBefore('.')
    val fractionPart = fixed.substringAfter('.', "").trimEnd('0')
    // Intl は、-0 も「-0」と書く。
    val sign = if (value < 0 || (value == 0.0 && 1.0 / value < 0)) "-" else ""
    val grouped = if (grouping) integerPart.reversed().chunked(3).joinToString(",").reversed() else integerPart

    return sign + grouped + if (fractionPart.isEmpty()) "" else ".$fractionPart"
}

// 数量を、読みやすい形にする（0.5 → 1/2、1.5 → 1 1/2）。Web の format-quantity.ts と同じ決まり。
// grouping が false のときは、桁区切りを付けない（入力欄に入れるとき）。
fun formatQuantity(value: Double, allowFractions: Boolean = true, grouping: Boolean = true): String {
    fun decimal(number: Double) = formatDecimal(number, maximumFractionDigits = 6, grouping = grouping)

    if (!allowFractions || !value.isFinite()) return decimal(value)

    val whole = floor(value + TOLERANCE)
    val fractionPart = value - whole

    if (abs(fractionPart) < TOLERANCE) return decimal(whole)

    for (denominator in quantityData.fractionDenominators) {
        val numerator = floor(fractionPart * denominator + 0.5).toInt()

        if (numerator in 1 until denominator && abs(fractionPart - numerator.toDouble() / denominator) < TOLERANCE) {
            return if (whole > 0) "${decimal(whole)} $numerator/$denominator" else "$numerator/$denominator"
        }
    }

    return decimal(value)
}

// 買うときの量（「2個」「1/3本」「1.5kg」）。重さ・体積は分数にせず、1,000g 以上は kg、1,000ml・1,000cc 以上は L で書く。
fun formatAmountForUnit(value: Double, unitLabel: String?): String = amountPartsForUnit(value, unitLabel).toString()

// 量の、数と単位（一覧で、数だけを大きく出すため）。
data class AmountParts(val amount: String, val unitLabel: String) {
    override fun toString(): String = amount + unitLabel
}

private fun amountPartsForUnit(value: Double, unitLabel: String?): AmountParts {
    val measure = findMeasureUnit(unitLabel)

    if (measure != null && !measure.isLarger && value.isFinite() && abs(value) >= quantityData.largerMeasureFactor) {
        // 元の単位の小数6桁までを 1000 で割っても、桁を失わないよう、9桁まで。
        val larger = formatDecimal(value / quantityData.largerMeasureFactor, maximumFractionDigits = 9, grouping = true)

        return AmountParts(larger, measure.counterpart)
    }

    return AmountParts(formatQuantity(value, allowFractions = measure == null), unitLabel ?: "")
}

// 在庫の単位での量を、丸めて書く（「約」は付けない）。個数は分数か小数第1位まで。g・ml は、10以上は整数、それ未満は小数第1位まで。
fun formatStockAmount(value: Double, stockUnitCode: StockUnitCode, stockUnitLabel: String): String =
    stockAmountParts(value, stockUnitCode, stockUnitLabel).toString()

fun stockAmountParts(value: Double, stockUnitCode: StockUnitCode, stockUnitLabel: String): AmountParts {
    val tenths = floor(value * 10 + 0.5) / 10

    if (stockUnitCode == StockUnitCode.Count) {
        val text = formatQuantity(value)

        return AmountParts(if ('.' in text) formatQuantity(tenths, allowFractions = false) else text, stockUnitLabel)
    }

    return amountPartsForUnit(if (value >= 10) floor(value + 0.5) else tenths, stockUnitLabel)
}
