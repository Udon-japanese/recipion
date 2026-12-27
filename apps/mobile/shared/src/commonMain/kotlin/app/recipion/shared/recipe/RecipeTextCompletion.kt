package app.recipion.shared.recipe

import app.recipion.shared.config.recipeData
import app.recipion.shared.ingredient.findIngredientCatalogEntry
import app.recipion.shared.ingredient.foldIngredientSearchText
import app.recipion.shared.ingredient.parseIngredientLine
import app.recipion.shared.ingredient.searchIngredientCatalog
import app.recipion.shared.ingredient.toHiragana
import app.recipion.shared.text.normalizeNfkc

// レシピの本文の補完。Web の get-recipe-text-completions.ts と同じ決まり（例は shared-data/test-cases/recipe-completion.json）。
// 見出しが1つもない文章では、材料か作り方かを見分けないので、食材名・材料名は出さない（Web は、文章の内容から見分ける）。

private val rules get() = recipeData.completion

data class RecipeTextSuggestion(
    val label: String,
    internal val insert: String,
    // 置き換える範囲。
    internal val from: Int,
    internal val to: Int,
    internal val isHeading: Boolean = false,
    // 入れたあとに、下書きのリンクとして覚えるもの。
    val link: RecipeLink? = null,
) {
    // 入れたあとの文章と、カーソルの位置。見出しのあとは、次の行へ移る。
    fun apply(text: String): Pair<String, Int> {
        val tail = text.substring(to)
        val lineBreak = if (isHeading && !tail.startsWith("\n")) "\n" else ""

        return text.substring(0, from) + insert + lineBreak + tail to from + insert.length + if (isHeading) 1 else 0
    }
}

// リンクの候補の元。users と others は、打った文字に合わせてサーバーから取ったもの。
data class RecipeLinkSources(
    val targets: List<RecipeLinkTarget> = emptyList(),
    val links: List<RecipeLinkView> = emptyList(),
    val users: List<LinkableUser> = emptyList(),
    val others: List<OtherRecipeTarget> = emptyList(),
)

// カーソルのある行。
private class CaretLine(text: String, val caret: Int) {
    val start = text.lastIndexOf('\n', caret - 1) + 1
    val before = text.substring(start, caret)
    val after = text.substring(caret).substringBefore('\n')
}

// カーソルが閉じていない [[ の中にあるとき、打った文字と、置き換える範囲。
private data class OpenLink(val typed: String, val from: Int, val to: Int)

private val closedLinkRest = Regex("^([^\\[\\]]*)(\\]{1,2})")

private fun CaretLine.openLink(): OpenLink? {
    val open = before.lastIndexOf("[[")

    if (open < 0) return null

    val typed = before.substring(open + 2)

    if (typed.any { it in "[]" }) return null

    val closed = closedLinkRest.find(after)

    return OpenLink(typed + closed?.groupValues?.get(1).orEmpty(), start + open, caret + (closed?.value?.length ?: 0))
}

// カーソルが [[@ のあとにあるとき、サーバーに聞くこと。
fun otherLinkQueryAt(text: String, caret: Int): OtherLinkQuery? = CaretLine(text, caret).openLink()?.let { parseOtherLinkQuery(it.typed) }

private fun parseHeading(line: String): RecipeSection? =
    rules.heading.pattern.regex.find(normalizeNfkc(line).trim())?.let { rules.heading.keywords[it.groupValues[1]] }

// 作り方・下準備で補完する、材料とグループの名前。
fun recipeNamesOf(text: String): List<String> {
    var section: RecipeSection? = null

    return text.lines().mapNotNull { line ->
        val heading = parseHeading(line)

        if (heading != null) section = heading
        if (heading != null || section != RecipeSection.Ingredients || rules.groupEnd.regex.containsMatchIn(normalizeNfkc(line).trim())) {
            return@mapNotNull null
        }

        parseIngredientLine(line.trim().replaceFirst(rules.bullet.regex, ""))
            ?.let { plainRecipeText(it.name.replaceFirst(rules.groupMark.regex, ""), emptyList()).trim() }
            ?.ifEmpty { null }
    }
}

/**
 * カーソルの位置に合う候補（なければ空）。
 * 書き終えた名前は出さないが、変換中（isComposing）は出す。
 */
fun completeRecipeText(
    text: String,
    caret: Int,
    recipeNames: List<String>,
    sources: RecipeLinkSources,
    isComposing: Boolean,
): List<RecipeTextSuggestion> {
    val line = CaretLine(text, caret)

    if (line.before.isBlank()) return emptyList()

    // [[ の中では、リンクの候補だけ。
    line.openLink()?.let { return completeLink(it, sources).take(rules.maxItems) }

    return completeHeading(line, isComposing).ifEmpty {
        val section = text.substring(0, line.start).lines().asReversed().firstNotNullOfOrNull(::parseHeading)
        val names = when (section) {
            RecipeSection.Ingredients -> completeIngredientName(line, isComposing)
            RecipeSection.Preparations, RecipeSection.Instructions -> completeRecipeName(line, recipeNames, isComposing)
            RecipeSection.Note, null -> emptyList()
        }

        (completeSymbol(line) + names).take(rules.maxItems)
    }
}

private fun completeLink(open: OpenLink, sources: RecipeLinkSources): List<RecipeTextSuggestion> {
    fun suggestRecipe(target: RecipeLinkTarget, hints: Map<String, String>, shownName: String): RecipeTextSuggestion {
        val label = resolveLinkLabel(shownName, target.publicId, sources.links)

        return RecipeTextSuggestion(
            label = listOfNotNull(target.name, hints[target.publicId]).joinToString(" ・ "),
            insert = "[[$label]]",
            from = open.from,
            to = open.to,
            link = RecipeLink(label, target.publicId, shownName),
        )
    }

    return when (val query = parseOtherLinkQuery(open.typed)) {
        null -> {
            val hints = linkTargetHints(sources.targets)

            filterByName(sources.targets, open.typed) { it.name }.map { suggestRecipe(it, hints, it.name) }
        }
        // 選んだら、続けて、その人のレシピを選ぶ。
        is OtherLinkQuery.Users -> filterLinkableUsers(sources.users, query.query).map {
            RecipeTextSuggestion("${it.name}（@${it.handle}）", insert = "[[@${it.handle}/", from = open.from, to = open.to)
        }
        is OtherLinkQuery.Recipes -> {
            val own = sources.others.filter { it.authorHandle == query.handle }
            val hints = linkTargetHints(own.map { it.toLinkTarget() })

            // 自分のレシピと名前が重ならないよう、作者の名前を付ける。
            filterByName(own, query.query) { it.name }.map { suggestRecipe(it.toLinkTarget(), hints, "${it.authorName}の${it.name}") }
        }
    }
}

private fun OtherRecipeTarget.toLinkTarget() = RecipeLinkTarget(publicId, name, createdAt)

private fun completeHeading(line: CaretLine, isComposing: Boolean): List<RecipeTextSuggestion> {
    val opener = rules.headingOpener.regex.find(line.before) ?: return emptyList()
    val rest = rules.headingRest.regex.find(line.after) ?: return emptyList()
    val typed = (opener.groupValues[2] + rest.groupValues[1]).trim()

    return rules.headings
        .filter { it.label.startsWith(typed) && (isComposing || line.after.isEmpty() || it.label != typed) }
        .map {
            RecipeTextSuggestion(
                label = it.insert,
                insert = it.insert,
                from = line.start + opener.groupValues[1].length,
                to = line.caret + line.after.length,
                isHeading = true,
            )
        }
}

private fun completeIngredientName(line: CaretLine, isComposing: Boolean): List<RecipeTextSuggestion> {
    val token = line.before.trimStart()
        .replaceFirst(rules.bullet.regex, "")
        .replaceFirst(rules.groupMark.regex, "")
        .trimStart()

    if (token.isEmpty() || token.any(::isNameBreak)) return emptyList()

    val rest = line.after.takeWhile { !isNameBreak(it) }
    val typed = token + rest

    return searchIngredientCatalog(typed, rules.maxItems + 1)
        .map { it.name }
        .filter { isComposing || it != typed }
        .map { RecipeTextSuggestion(it, it, from = line.caret - token.length, to = line.caret + rest.length) }
}

private fun isNameBreak(char: Char): Boolean = rules.nameBreak.regex.matches(char.toString())

private fun isSegmentBreak(char: Char): Boolean = rules.segmentBreak.regex.matches(char.toString())

// カーソルの前後の、打ったとみなす文字の範囲。
private class TypedSpan(val text: String, val from: Int, val to: Int)

// カーソルの前の1文字以上と、後ろの文字を合わせた範囲を、長い順に。
private fun CaretLine.typedSpans(minLength: Int, maxLength: Int): Sequence<TypedSpan> {
    val segment = before.takeLastWhile { !isSegmentBreak(it) }.takeLast(maxLength)
    val rest = after.takeWhile { !isSegmentBreak(it) }.take(maxLength)

    return (segment.length + rest.length downTo minLength).asSequence().flatMap { total ->
        (minOf(total, segment.length) downTo maxOf(1, total - rest.length)).asSequence().map { size ->
            TypedSpan(segment.takeLast(size) + rest.take(total - size), from = caret - size, to = caret + total - size)
        }
    }
}

private fun completeRecipeName(line: CaretLine, recipeNames: List<String>, isComposing: Boolean): List<RecipeTextSuggestion> {
    val spans = line.typedSpans(rules.minRecipeNameLength, rules.maxSegmentLength).map { it to foldIngredientSearchText(it.text) }.toList()

    return recipeNames.distinct().mapNotNull { name ->
        val foldedName = foldIngredientSearchText(name)
        val entry = findIngredientCatalogEntry(name)
        val terms = listOf(foldedName) +
            entry?.let { (listOf(it.name) + it.aliases + listOfNotNull(it.reading)).map(::foldIngredientSearchText) }.orEmpty()
        val (span, typed) = spans.find { (_, typed) ->
            terms.any { it.startsWith(typed) }
        } ?: return@mapNotNull null

        if (!isComposing && typed == foldedName) null else RecipeTextSuggestion(name, name, span.from, span.to)
    }.sortedByDescending { it.to - it.from }
}

// 「ほし」「すたー」のような読み仮名から、グループの印などの記号を出す。
private fun completeSymbol(line: CaretLine): List<RecipeTextSuggestion> =
    line.typedSpans(rules.minSymbolReadingLength, rules.maxSymbolReadingLength)
        .map { span ->
            val typed = toHiragana(normalizeNfkc(span.text))

            rules.symbols
                .filter { symbol -> symbol.readings.any { it.startsWith(typed) } }
                .map { RecipeTextSuggestion("${it.symbol}（${it.readings.first()}）", it.symbol, span.from, span.to) }
        }
        .firstOrNull { it.isNotEmpty() }
        .orEmpty()
