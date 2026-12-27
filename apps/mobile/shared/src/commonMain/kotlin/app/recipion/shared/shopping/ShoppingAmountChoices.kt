package app.recipion.shared.shopping

import app.recipion.shared.config.shoppingData
import app.recipion.shared.ingredient.findIngredientCatalogEntry
import app.recipion.shared.ingredient.normalizeIngredientName
import app.recipion.shared.quantity.formatAmountForUnit
import app.recipion.shared.quantity.parseQuantityInput

// 数量・単位・換算を、1回で入れるチップ（前の買い方・よく使う数量）。
data class ShoppingAmountChoice(
    val label: String,
    val quantity: Double,
    val unitLabel: String?,
    val inventoryConversion: InventoryConversion?,
) {
    internal fun isSameAmount(other: ShoppingAmountChoice): Boolean =
        quantity == other.quantity &&
            unitLabel.orEmpty() == other.unitLabel.orEmpty() &&
            inventoryConversion.isSameContent(other.inventoryConversion)
}

private fun InventoryConversion?.isSameContent(other: InventoryConversion?): Boolean =
    this?.copy(isApproximate = null) == other?.copy(isApproximate = null)

fun ShoppingItemDraft.isChosen(choice: ShoppingAmountChoice): Boolean =
    parseQuantityInput(quantityText) == choice.quantity &&
        unitLabel == choice.unitLabel.orEmpty() &&
        inventoryConversion.isSameContent(choice.inventoryConversion)

private fun rememberedChoice(quantity: Double, unitLabel: String?, conversion: InventoryConversion?): ShoppingAmountChoice {
    val converted = convertedAmountLabel(quantity, conversion)?.let { "（$it）" }.orEmpty()

    return ShoppingAmountChoice(formatAmountForUnit(quantity, unitLabel) + converted, quantity, unitLabel, conversion)
}

/**
 * 食材の、覚えた買い方（最大2つ）。先頭は前回の数量・単位、続けて、ほかの換算の記憶を新しい順に。
 * Web の listRememberedShoppingChoices と同じ決まり。
 */
fun listRememberedChoices(itemName: String, memo: ShoppingMemoData): List<ShoppingAmountChoice> {
    val nameKey = normalizeIngredientName(itemName) ?: return emptyList()
    val memory = memo.findItemMemory(itemName)
    val usual = memory?.let { memo.findConversionMemory(itemName, it.unitLabel) }
    val latest = memory?.let {
        rememberedChoice(it.quantity, it.unitLabel, usual?.inventoryConversion ?: inferInventoryConversion(itemName, it.unitLabel))
    }
    val others = memo.conversionMemories
        .filter { it.nameKey == nameKey && it != usual }
        .sortedByDescending { it.usedAt }
        .map { rememberedChoice(it.quantity ?: 1.0, it.unitLabel, it.inventoryConversion) }

    return (listOfNotNull(latest) + others).take(shoppingData.maxConversionMemoriesPerItem)
}

// 覚えた買い方に続けて、カタログのよく使う数量（覚えた買い方と同じものは、重ねない）。
fun listAmountChoices(itemName: String, memo: ShoppingMemoData): List<ShoppingAmountChoice> {
    val remembered = listRememberedChoices(itemName, memo)
    val presets = findIngredientCatalogEntry(itemName)?.presets.orEmpty()
        .map { ShoppingAmountChoice(it.label, it.quantity, it.unitLabel, it.inventoryConversion) }

    return remembered + presets.filter { preset -> remembered.none(preset::isSameAmount) }
}

internal fun rememberConversionChange(
    memo: ShoppingMemoData,
    item: ShoppingItem,
    usedAt: Double,
    createId: () -> String = ::randomRecordId,
): ShoppingMemoChange =
    item.inventoryConversion?.let { rememberConversionChange(memo, item.name, item.unitLabel, it, item.quantity, usedAt, createId) }
        ?: ShoppingMemoChange()

/**
 * 自分で決めた換算を、その食材の記憶にする。同じ中身の記憶があれば、数量と使った時刻だけを新しくし、
 * 食材ごとの上限を超えたら、古いものから消す。Web の planConversionMemoryUpdate と同じ決まり。
 */
internal fun rememberConversionChange(
    memo: ShoppingMemoData,
    itemName: String,
    unitLabel: String?,
    conversion: InventoryConversion,
    // 在庫の画面で決めた換算は、買う数量がない（覚えた数量のまま）。
    quantity: Double?,
    usedAt: Double,
    createId: () -> String = ::randomRecordId,
): ShoppingMemoChange {
    val nameKey = normalizeIngredientName(itemName) ?: return ShoppingMemoChange()
    val sameItem = memo.conversionMemories.filter { it.nameKey == nameKey }
    val same = sameItem.find { isSameUnit(it.unitLabel, unitLabel) && it.inventoryConversion.isSameContent(conversion) }
    val key = same?.key ?: createId()

    return ShoppingMemoChange(
        put = listOf(ShoppingConversionMemory(key, nameKey, unitLabel, conversion, quantity ?: same?.quantity, usedAt)),
        delete = sameItem.filter { it.key != key }
            .sortedByDescending { it.usedAt }
            .drop(shoppingData.maxConversionMemoriesPerItem - 1),
    )
}
