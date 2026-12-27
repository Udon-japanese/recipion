package app.recipion.shared.quantity

import app.recipion.shared.config.ingredientLineData

private val rules get() = ingredientLineData.kanjiNumber

// 100 未満の整数。「十二」「二十」「二十三」「二〇」。ほかの形は読まない。
private fun parseKanjiInteger(text: String): Int? {
    fun digit(value: String): Int? = rules.digitValues[value]

    if ('十' in text) {
        val (tens, ones) = text.split('十').takeIf { it.size == 2 } ?: return null

        // 「〇十」「二十〇」は読まない。
        fun part(value: String, empty: Int): Int? = if (value.isEmpty()) empty else digit(value)?.takeIf { it > 0 }

        return (part(tens, empty = 1) ?: return null) * 10 + (part(ones, empty = 0) ?: return null)
    }

    if (text.length > 2) return null

    return text.fold(0) { value, character -> value * 10 + (digit(character.toString()) ?: return null) }.takeIf { it > 0 }
}

// 漢数字の数量を、半角の数字の表記（「1」「0.5」「1/2」「1と1/2」）にする。読めなければ null。
private fun kanjiNumberToDigits(text: String): String? {
    if (text == "半") return "0.5"

    rules.patterns.mixed.regex.matchEntire(text)?.let { match ->
        val (whole, denominator, numerator) = match.groupValues.drop(1).map { parseKanjiInteger(it) ?: return null }

        return "${whole}と$numerator/$denominator"
    }
    rules.patterns.fraction.regex.matchEntire(text)?.let { match ->
        val (denominator, numerator) = match.groupValues.drop(1).map { parseKanjiInteger(it) ?: return null }

        return "$numerator/$denominator"
    }

    return parseKanjiInteger(text)?.toString()
}

// 文字列の中の漢数字の数量を、すべて半角の数字に置き換える（読めないものは、そのまま）。Web の replaceKanjiNumbers と同じ決まり。
internal fun replaceKanjiNumbers(text: String): String =
    rules.patterns.number.regex.replace(text) { kanjiNumberToDigits(it.value) ?: it.value }
