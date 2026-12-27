package app.recipion.shared.shopping

import app.recipion.shared.ingredient.normalizeIngredientName
import app.recipion.shared.text.foldText

// 食材の、前の買い方（最後に足した・買ったときの数量・単位・カテゴリ）。
fun ShoppingMemoData.findItemMemory(itemName: String): ShoppingItemMemory? {
    val nameKey = normalizeIngredientName(itemName) ?: return null

    return itemMemories.find { it.nameKey == nameKey }
}

// 食材と単位の換算の記憶（いちばん新しく使ったもの）。
internal fun ShoppingMemoData.findConversion(itemName: String, unitLabel: String?): InventoryConversion? {
    val nameKey = normalizeIngredientName(itemName) ?: return null
    val unit = foldText(unitLabel.orEmpty())

    return conversionMemories
        .filter { it.nameKey == nameKey && foldText(it.unitLabel.orEmpty()) == unit }
        .maxByOrNull { it.usedAt }
        ?.inventoryConversion
}

internal fun ShoppingItem.toMemory(usedAt: Double): ShoppingItemMemory? =
    normalizeIngredientName(name)?.let {
        ShoppingItemMemory(it, quantity, unitLabel, categoryId, categoryAssignment, usedAt)
    }
