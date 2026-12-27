package app.recipion.shared.quantity

import app.recipion.shared.config.quantityData
import app.recipion.shared.text.normalizeNfkc
import app.recipion.shared.text.toFixedString

// \d は使わない（Android の正規表現では、アラビア数字以外の数字にも当たる。JS は 0〜9 だけ）。
private val groupedNumber = Regex("""^[0-9]{1,3}(?:,[0-9]{3})+(?:\.[0-9]+)?$""")
private val mixedNumber = Regex("""^([0-9]+)(?:\s+|と)([0-9]+)/([0-9]+)$""")
private val fractionNumber = Regex("""^([0-9]+)/([0-9]+)$""")
private val decimalNumber = Regex("""^(?:[0-9]+(?:\.[0-9]+)?|\.[0-9]+)$""")

// 数量の入力（「1/2」「1と1/2」「1½」「0.5」）を数にする。読めなければ null。Web の parse-quantity-input.ts と同じ決まり。
fun parseQuantityInput(text: String): Double? {
    // 「1½」を「1 1/2」と読むため、NFKC の前に直す。
    val replaced = quantityData.vulgarFractions.entries.fold(text) { current, (character, fraction) ->
        current.replace(character, " $fraction")
    }
    // NFKC は「½」を「1⁄2」（分数のスラッシュ）にするため、通常のスラッシュに直す。
    val normalized = normalizeNfkc(replaced).replace('⁄', '/').trim()

    if (groupedNumber.matches(normalized)) return round6(normalized.replace(",", "").toDouble())
    if (decimalNumber.matches(normalized)) return round6(normalized.toDouble())

    mixedNumber.matchEntire(normalized)?.let { match ->
        val (whole, numerator, denominator) = match.destructured

        return divide(numerator, denominator)?.let { round6(whole.toDouble() + it) }
    }

    return fractionNumber.matchEntire(normalized)?.let { match ->
        val (numerator, denominator) = match.destructured

        divide(numerator, denominator)?.let(::round6)
    }
}

private fun divide(numerator: String, denominator: String): Double? {
    val divisor = denominator.toDouble()

    return if (divisor == 0.0) null else numerator.toDouble() / divisor
}

internal fun round6(value: Double): Double =
    if (value.isFinite()) toFixedString(value, 6).toDouble() else value
