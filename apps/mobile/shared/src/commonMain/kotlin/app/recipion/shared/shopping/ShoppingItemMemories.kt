package app.recipion.shared.shopping

import app.recipion.shared.ingredient.normalizeIngredientName
import app.recipion.shared.text.foldText

// 食材の、前の買い方（最後に足した・買ったときの数量・単位・カテゴリ）。
fun ShoppingMemoData.findItemMemory(itemName: String): ShoppingItemMemory? {
    val nameKey = normalizeIngredientName(itemName) ?: return null

    return itemMemories.find { it.nameKey == nameKey }
}

internal fun isSameUnit(left: String?, right: String?): Boolean = foldText(left.orEmpty()) == foldText(right.orEmpty())

// 食材と単位の換算の記憶（いちばん新しく使ったもの）。
internal fun ShoppingMemoData.findConversionMemory(itemName: String, unitLabel: String?): ShoppingConversionMemory? {
    val nameKey = normalizeIngredientName(itemName) ?: return null

    return conversionMemories
        .filter { it.nameKey == nameKey && isSameUnit(it.unitLabel, unitLabel) }
        .maxByOrNull { it.usedAt }
}

internal fun ShoppingItem.toMemory(usedAt: Double): ShoppingItemMemory? =
    normalizeIngredientName(name)?.let {
        ShoppingItemMemory(it, quantity, unitLabel, categoryId, categoryAssignment, usedAt)
    }
