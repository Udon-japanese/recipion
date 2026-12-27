package app.recipion.shared.text

import java.math.BigDecimal
import java.math.RoundingMode

internal actual fun toFixedString(value: Double, digits: Int): String {
    val text = BigDecimal(value).setScale(digits, RoundingMode.HALF_UP).toPlainString()

    // toFixed は、負の数が丸めで 0 になっても「-0.00」と書く（BigDecimal は符号を失う）。
    return if (value < 0 && !text.startsWith("-")) "-$text" else text
}
