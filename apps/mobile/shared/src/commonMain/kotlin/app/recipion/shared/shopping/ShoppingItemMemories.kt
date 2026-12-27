package app.recipion.shared.shopping

import app.recipion.shared.ingredient.normalizeIngredientName
import app.recipion.shared.itemcategory.inferItemCategory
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

// カテゴリを、前の買い方（なければ、名前からの推定）で埋める。
internal fun ShoppingItemDraft.withRememberedCategory(memo: ShoppingMemoData): ShoppingItemDraft {
    val memory = memo.findItemMemory(name)

    return copy(
        categoryId = if (memory != null) memory.categoryId else inferItemCategory(name),
        isCategoryManual = memory?.categoryAssignment == CategoryAssignment.Manual,
    )
}

// 前の買い方のカテゴリで、一覧の最後に足す項目を作る。
internal fun createRememberedItem(
    draft: ShoppingItemDraft,
    quantity: Double,
    memo: ShoppingMemoData,
    now: String,
    createId: () -> String,
): ShoppingItem {
    val memory = memo.findItemMemory(draft.name)
    val created = createShoppingItem(draft.withRememberedCategory(memo), memo, now, createId)

    return created.copy(
        quantity = quantity,
        // 「なし」を選んだことも、覚えたとおりにする。
        categoryAssignment = if (memory != null) memory.categoryAssignment else created.categoryAssignment,
    )
}
