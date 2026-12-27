package app.recipion.shared.shopping

import app.recipion.shared.config.ShoppingData
import app.recipion.shared.config.ingredientLineData
import app.recipion.shared.config.quantityData
import app.recipion.shared.config.shoppingData
import app.recipion.shared.ingredient.findIngredientCatalogEntry
import app.recipion.shared.ingredient.normalizeIngredientName
import app.recipion.shared.ingredient.parseIngredientLine
import app.recipion.shared.ingredient.searchIngredientCatalog
import app.recipion.shared.ingredient.toInputUnitCode
import app.recipion.shared.itemcategory.inferItemCategory
import app.recipion.shared.quantity.formatAmountForUnit
import app.recipion.shared.text.foldText
import app.recipion.shared.text.normalizeNfkc

// 「まとめて追加」：買うものを1行に1つ書いて（貼り付けて）、読み取った結果を確かめてから、まとめて足す。

private val rules get() = ingredientLineData.shoppingMemo
private val texts: ShoppingData.BulkAdd get() = shoppingData.bulkAdd

// 書いた1行を読んだ結果。
data class ShoppingBulkLine(
    val name: String,
    val quantity: Double,
    val unitLabel: String?,
    val storeId: String? = null,
    // 書いた店が登録にないとき、その名前（店は付けない）。
    val unknownStoreName: String? = null,
    // 単位を書いていない（前の買い方などで補う）。
    val isUnitless: Boolean = false,
    val inventoryConversion: InventoryConversion? = null,
) {
    // 数量も単位もない行は、出さない。
    val amountLabel: String? get() = if (unitLabel == null && quantity == 1.0) null else formatAmountForUnit(quantity, unitLabel)
}

private fun MatchResult.group(name: String): String = groups[name]?.value.orEmpty()

private fun readItem(text: String): ShoppingBulkLine? {
    rules.patterns.times.regex.find(text)?.let {
        return ShoppingBulkLine(it.group("name").trim(), it.group("count").toDouble(), rules.defaultUnit)
    }

    val parsed = parseIngredientLine(text) ?: return null
    val (name, amountText, quantity, unitLabel) = parsed

    if (amountText != null) {
        // 「塩 少々」「醤油 大さじ2」などの分量は、買う数量としては使わない。
        return if (quantity != null && quantity > 0 && unitLabel != null && unitLabel !in rules.recipeOnlyUnits) {
            ShoppingBulkLine(name, quantity, unitLabel)
        } else {
            ShoppingBulkLine(name, 1.0, null, isUnitless = true)
        }
    }

    // 「牛乳 2」「レタス 1/2」。
    rules.patterns.unitless.regex.find(text)?.let { match ->
        val numbers = match.group("number").split("/").map { it.toDouble() }
        val number = if (numbers.size == 2) numbers[0] / numbers[1] else numbers[0]

        if (number.isFinite() && number > 0) {
            return ShoppingBulkLine(match.group("name").trim(), number, rules.defaultUnit, isUnitless = true)
        }
    }

    return ShoppingBulkLine(name, 1.0, null, isUnitless = true)
}

private data class StoreTarget(val storeId: String? = null, val unknownName: String? = null)

// 書いた文章を読む。店の名前だけの行から下は、その店。Web の parseShoppingMemo と同じ決まり。
internal fun parseShoppingMemo(text: String, stores: List<ShoppingStore>): List<ShoppingBulkLine> {
    fun storeOf(name: String) = stores.findLast { isSameStoreName(it.name, name) }
    fun resolve(name: String) = storeOf(name)?.let { StoreTarget(it.id) } ?: StoreTarget(unknownName = name.trim())

    var current = StoreTarget()

    return text.split("\n").mapNotNull { rawLine ->
        val line = normalizeNfkc(rawLine.trim()).ifEmpty { return@mapNotNull null }
        val heading = rules.patterns.headingDecoration.regex.replace(line, "").trim()

        if (heading.isNotEmpty() && (line.startsWith("@") || storeOf(heading) != null)) {
            current = resolve(heading)
            return@mapNotNull null
        }

        val inlineStore = rules.patterns.inlineStore.regex.find(line)
        val target = inlineStore?.let { resolve(it.group("store")) } ?: current

        readItem(inlineStore?.group("body")?.trim() ?: line)
            ?.takeIf { it.name.isNotEmpty() }
            ?.copy(storeId = target.storeId, unknownStoreName = target.unknownName)
    }
}

// カタログの一般的な売られ方（卵 → 1パック＝10個）。
private fun catalogUsualConversion(itemName: String): Pair<String, InventoryConversion>? {
    val entry = findIngredientCatalogEntry(itemName) ?: return null
    val usual = entry.usualRetailUnit ?: return null
    // 有無だけで管理する食材は、量の換算がいらない。
    val isPresence = entry.defaultTrackingMode == InventoryTrackingMode.Presence

    return usual.unitLabel to InventoryConversion(
        inputUnitCode = toInputUnitCode(usual.unitLabel),
        stockUnitCode = entry.stockUnitCode,
        stockUnitLabel = quantityData.defaultStockUnitLabels.getValue(entry.stockUnitCode),
        stockQuantityPerInputUnit = if (isPresence) 1.0 else usual.quantity,
        trackingMode = entry.defaultTrackingMode,
        isApproximate = true.takeIf { usual.approximate && !isPresence },
    )
}

// 単位のない行は、前の買い方 → いつもの単位 → カタログの順に補う。単位を書いた行には、その単位の換算だけを付ける。
// Web の applyConversionDefaults と同じ決まり。
private fun ShoppingBulkLine.withDefaults(memo: ShoppingMemoData): ShoppingBulkLine {
    if (!isUnitless) return copy(inventoryConversion = memo.findConversionMemory(name, unitLabel)?.inventoryConversion)

    memo.findItemMemory(name)?.let { memory ->
        return copy(
            quantity = if (unitLabel == null) memory.quantity else quantity,
            unitLabel = memory.unitLabel,
            inventoryConversion = memo.findConversionMemory(name, memory.unitLabel)?.inventoryConversion,
        )
    }

    val nameKey = normalizeIngredientName(name)
    val (unit, conversion) = memo.conversionMemories.filter { it.nameKey == nameKey }.maxByOrNull { it.usedAt }
        ?.let { it.unitLabel to it.inventoryConversion }
        ?: catalogUsualConversion(name)
        ?: return this

    return copy(unitLabel = unit, inventoryConversion = conversion)
}

internal fun readShoppingMemo(text: String, memo: ShoppingMemoData): List<ShoppingBulkLine> =
    parseShoppingMemo(text, memo.stores).map { it.withDefaults(memo) }

private fun ShoppingBulkLine.toDraft(memo: ShoppingMemoData): ShoppingItemDraft {
    val memory = memo.findItemMemory(name)

    return ShoppingItemDraft(
        name = name,
        unitLabel = unitLabel.orEmpty(),
        inventoryConversion = inventoryConversion,
        categoryId = if (memory != null) memory.categoryId else inferItemCategory(name),
        isCategoryManual = memory?.categoryAssignment == CategoryAssignment.Manual,
        storeId = storeId,
    )
}

// 足せない行があれば、その理由。1行でもあれば、どれも足さない。
internal fun bulkAddError(lines: List<ShoppingBulkLine>): String? =
    lines.firstNotNullOfOrNull { line ->
        val message = line.toDraft(ShoppingMemoData()).errorMessage()
            ?: quantityData.errorMessages.unreadable.takeIf { !line.quantity.isFinite() }

        message?.let { "「${line.name.take(20)}」：$it" }
    }

// 読んだ行を、書いた順に一覧の最後に足す。店を書いた行だけ、「いつも買う店」にも覚える。
internal fun bulkAddChange(
    lines: List<ShoppingBulkLine>,
    memo: ShoppingMemoData,
    branch: ShoppingSheetTarget.AddToBranch?,
    now: String = isoTimestampNow(),
    usedAt: Double = nowMillis(),
    createId: () -> String = ::randomRecordId,
): ShoppingMemoChange =
    lines.fold(memo to ShoppingMemoChange()) { (current, change), line ->
        val memory = memo.findItemMemory(line.name)
        val created = createShoppingItem(line.toDraft(memo), current, now, createId)
        val item = created.copy(
            quantity = line.quantity,
            // 「なし」を選んだことも、覚えたとおりにする。
            categoryAssignment = if (memory != null) memory.categoryAssignment else created.categoryAssignment,
            branchId = branch?.branchId,
            branchSide = branch?.side,
        )
        val storeChange = if (item.storeId == null) ShoppingMemoChange() else rememberStoreChange(memo, item)

        current.copy(items = current.items + item) to
            change + ShoppingMemoChange(put = listOfNotNull(item, item.toMemory(usedAt))) + storeChange
    }.second

data class ShoppingMemoSuggestion(val label: String, val isStore: Boolean)

// from から to までの、書きかけの文字を、選んだ候補で置き換える。
data class ShoppingMemoCompletion(val suggestions: List<ShoppingMemoSuggestion>, val from: Int, val to: Int) {
    // 置き換えた文章と、カーソルの位置。
    fun apply(text: String, suggestion: ShoppingMemoSuggestion): Pair<String, Int> =
        text.replaceRange(from, to, suggestion.label) to from + suggestion.label.length
}

/**
 * カーソルのある行の、書きかけの名前の候補。行の途中と、数量を書き始めたあとは出さない。
 * 書き終えた名前は出さないが、変換中（isComposing）は出す。Web の getShoppingMemoCompletion と同じ決まり。
 */
fun completeShoppingMemo(text: String, caret: Int, stores: List<ShoppingStore>, isComposing: Boolean): ShoppingMemoCompletion? {
    if (caret < text.length && text[caret] != '\n') return null

    val lineStart = text.lastIndexOf('\n', caret - 1) + 1
    val line = text.substring(lineStart, caret)
    val typed = line.trimStart()
    val from = caret - typed.length

    fun isShown(name: String, folded: String) = isComposing || foldText(name) != folded
    fun storesStartingWith(folded: String) = stores
        .filter { isShown(it.name, folded) && foldText(it.name).startsWith(folded) }
        .map { ShoppingMemoSuggestion(it.name, isStore = true) }

    val at = typed.lastIndexOfAny(charArrayOf('@', '＠'))

    if (at != -1) {
        return storesStartingWith(foldText(typed.substring(at + 1))).take(texts.maxSuggestions)
            .ifEmpty { null }
            ?.let { ShoppingMemoCompletion(it, from + at + 1, caret) }
    }

    val normalized = normalizeNfkc(typed)

    if (normalized.isEmpty() || normalized.any { it in '0'..'9' || it in "×xX" }) return null

    val folded = foldText(typed)
    val headings = storesStartingWith(folded).take(texts.minStoreSuggestions)
    val ingredients = searchIngredientCatalog(typed, texts.maxSuggestions + 1).map { it.name }
        .filter { isShown(it, folded) }
        .take(texts.maxSuggestions - headings.size)
        .map { ShoppingMemoSuggestion(it, isStore = false) }

    return (ingredients + headings).ifEmpty { null }?.let { ShoppingMemoCompletion(it, from, caret) }
}

// 開いている「まとめて追加」。
data class ShoppingBulkAdd(
    // 条件つきのメモの片方の側に足すとき（null は、ふつうの一覧）。
    val branch: ShoppingSheetTarget.AddToBranch? = null,
    val text: String = "",
    val lines: List<ShoppingBulkLine> = emptyList(),
    val errorMessage: String? = null,
) {
    val unknownStoreNames: List<String> get() = lines.mapNotNull { it.unknownStoreName }.distinct()

    companion object {
        val label: String get() = texts.label
        val hint: String get() = texts.hint
        val placeholder: String get() = texts.placeholder
        val unknownStoresHint: String get() = texts.unknownStoresHint
        val emptyPreview: String get() = texts.emptyPreview
    }
}
