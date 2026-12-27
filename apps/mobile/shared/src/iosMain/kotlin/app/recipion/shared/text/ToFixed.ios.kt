package app.recipion.shared.text

import platform.Foundation.NSString
import platform.Foundation.stringWithFormat

// double の小数部を、丸めずに書き切れる桁数。
private const val EXACT_FRACTION_DIGITS = 1074

// 書式の丸めは、ちょうど半分を偶数へ丸める（toFixed は大きい方）。正確な値を書き出して、自分で四捨五入する。
internal actual fun toFixedString(value: Double, digits: Int): String {
    val exact = NSString.stringWithFormat("%.${EXACT_FRACTION_DIGITS}f", value)
    val negative = exact.startsWith("-")
    val integerPart = exact.removePrefix("-").substringBefore('.')
    val fractionPart = exact.substringAfter('.')
    val kept = (integerPart + fractionPart.take(digits)).toCharArray()
    var carry = fractionPart[digits] >= '5'

    for (index in kept.indices.reversed()) {
        if (!carry) break

        carry = kept[index] == '9'
        kept[index] = if (carry) '0' else kept[index] + 1
    }

    val rounded = (if (carry) "1" else "") + kept.concatToString()
    val split = rounded.length - digits
    val text = if (digits == 0) rounded else "${rounded.take(split)}.${rounded.drop(split)}"

    return if (negative) "-$text" else text
}
