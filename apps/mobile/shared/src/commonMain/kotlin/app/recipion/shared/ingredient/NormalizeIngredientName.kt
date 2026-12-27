package app.recipion.shared.ingredient

import app.recipion.shared.text.normalizeNfkc

// JS の \s と同じ文字（NFKC のあとに残るもの）。\s は、JVM と Android で当たる文字が違う。
internal val whitespaces = Regex("[\\t-\\r \\u1680\\u2028\\u2029\\uFEFF]+")

internal fun toHiragana(text: String): String = text.map { if (it in 'ァ'..'ヶ') it - 0x60 else it }.joinToString("")

// 照合に使う名前：NFKC・空白・大文字小文字・ひらがなとカタカナの違いをそろえる。
// Web の normalize-ingredient-name.ts と同じ決まり（同期する記憶のキーなので、同じ文字列になること）。空の名前は null。
fun normalizeIngredientName(name: String): String? =
    normalizeNfkc(name).replace(whitespaces, " ").trim(' ').lowercase()
        .let(::toHiragana)
        .ifEmpty { null }

// 検索に使う形。空白は、すべて除く。Web の foldIngredientSearchText と同じ決まり。
internal fun foldIngredientSearchText(text: String): String =
    toHiragana(normalizeNfkc(text).lowercase().replace(whitespaces, ""))
