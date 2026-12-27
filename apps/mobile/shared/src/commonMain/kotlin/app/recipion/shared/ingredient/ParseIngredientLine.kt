package app.recipion.shared.ingredient

import app.recipion.shared.config.ingredientLineData
import app.recipion.shared.quantity.replaceKanjiNumbers
import app.recipion.shared.text.normalizeNfkc

// 材料の1行（「しょうゆ 大さじ1」）を読んだ結果。分量の書いていない行は、amountText が null。
internal data class ParsedIngredientLine(val name: String, val amountText: String?, val quantity: Double?, val unitLabel: String?)

private val rules get() = ingredientLineData.ingredientLine
private val patterns get() = rules.patterns

private fun MatchResult.group(name: String): String = groups[name]?.value.orEmpty()

// 行の終わりの分量の漢数字だけを、半角の数字にする。読めるものがなければ、そのまま返す。
private fun convertKanjiAmount(text: String): String {
    for (pattern in patterns.kanjiAmounts) {
        val match = pattern.regex.find(text) ?: continue
        val number = match.group("number")
        val converted = replaceKanjiNumbers(number)

        if (converted != number) return match.group("head") + match.group("amount").replaceFirst(number, converted)
    }

    return text
}

private val spaces = Regex("\\s+")

private fun parseFraction(text: String): Double {
    val numbers = text.split("/").map { it.toDouble() }

    return if (numbers.size == 2) numbers[0] / numbers[1] else numbers[0]
}

// 「1 1/2」「1と1/2」（帯分数）、「1/2」、「1.5」。
private fun parseNumericQuantity(text: String): Double =
    text.trim().replaceFirst("と", " ").split(spaces).sumOf(::parseFraction)

private data class Amount(val quantity: Double?, val unitLabel: String?)

// 分量の文字から、数量と単位を読む。範囲（「60~70g」）は1つの数値にしない。
private fun readAmount(amountText: String): Amount {
    val readable = convertKanjiAmount(amountText)

    return Amount(
        quantity = patterns.quantity.regex.find(readable)
            ?.takeIf { patterns.range.regex.find(readable) == null }
            ?.let { parseNumericQuantity(it.value) },
        unitLabel = patterns.unit.regex.find(readable)?.value?.let { rules.unitAliases[it] ?: it.lowercase() },
    )
}

// 原文の表記は、amountText に残す。
private fun parsedLine(name: String, amountText: String, supplement: String = ""): ParsedIngredientLine {
    val amount = readAmount(amountText)

    return ParsedIngredientLine(name.trim(), amountText.trim() + supplement, amount.quantity, amount.unitLabel)
}

internal data class AmountRange(val min: Double, val max: Double)

// 分量の原文が範囲（「60~70g」「大さじ二〜三」）のとき、その下限と上限。範囲でなければ null。
internal fun parseAmountRange(amountText: String): AmountRange? =
    patterns.rangeCapture.regex.find(convertKanjiAmount(normalizeNfkc(amountText)))?.let { match ->
        val ends = listOf("min", "max").map { parseNumericQuantity(match.group(it)) }

        AmountRange(ends.min(), ends.max())
    }

// 分量の終わりの、括弧つきの補足（「(250g)」「(木綿)」）。なければ null。
internal fun amountSupplement(amountText: String): String? =
    patterns.trailingSupplement.regex.find(normalizeNfkc(amountText))?.group("supplement")?.trim()

// 分量の言い換え（「1枚(250g)」の 250g）。範囲（「1枚(200~250g)」）なら、quantity は null で range を持つ。
internal data class AlternateAmount(val quantity: Double?, val unitLabel: String?, val range: AmountRange?)

// 括弧つきの補足が、分量の言い換えなら、その数量と単位。補足でない・分量でなければ null。
internal fun parseAlternateAmount(amountText: String): AlternateAmount? {
    val content = amountSupplement(amountText)?.drop(1)?.dropLast(1)?.trim() ?: return null

    if (patterns.standaloneAmounts.none { it.regex.containsMatchIn(convertKanjiAmount(content)) }) return null

    val amount = readAmount(content)
    val range = parseAmountRange(content)

    return if (amount.quantity == null && range == null) null else AlternateAmount(amount.quantity, amount.unitLabel, range)
}

// 材料の1行を、名前と分量に分ける。空の行は null。Web の parse-ingredient-line.ts と同じ決まり。
internal fun parseIngredientLine(input: String): ParsedIngredientLine? {
    val text = normalizeNfkc(input.trim()).ifEmpty { return null }

    // 終わりの括弧つきの補足を除いて読む。分量が読めないとき（「ソーセージ(ベーコン)」）は、名前の一部とみなす。
    patterns.trailingSupplement.regex.find(text)?.let { match ->
        val line = parseIngredientLine(match.group("body"))

        if (line?.amountText != null) return parsedLine(line.name, line.amountText, match.group("supplement").trim())
    }

    // 分量は行の終わりなので、漢数字を直しても、分量の始まる位置は変わらない。
    val converted = convertKanjiAmount(text)

    for (pattern in patterns.measuredAmounts) {
        val match = pattern.regex.find(converted) ?: continue

        return parsedLine(match.group("name"), text.substring(converted.length - match.group("amount").length))
    }

    patterns.ratioWord.regex.find(text)?.let { match ->
        val word = match.group("amount")

        return ParsedIngredientLine(match.group("name").trim(), word, rules.ratioWords[word], "量")
    }

    val match = patterns.bareFraction.regex.find(text) ?: patterns.descriptiveAmount.regex.find(text)

    return match?.let { parsedLine(it.group("name"), it.group("amount")) } ?: ParsedIngredientLine(text, null, null, null)
}
