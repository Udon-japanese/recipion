package app.recipion.shared.shopping

import app.recipion.shared.config.quantityData
import app.recipion.shared.config.shoppingData
import app.recipion.shared.ingredient.findIngredientCatalogEntry
import app.recipion.shared.ingredient.normalizeIngredientName
import app.recipion.shared.quantity.findMeasureUnit
import app.recipion.shared.quantity.normalizeUnit
import app.recipion.shared.quantity.toggleMeasureUnit

// 単位を見分けるキー。重さ・体積は、大きさによらず1つ（g と kg は同じチップ）。
private fun unitKey(unit: String): String = findMeasureUnit(unit)?.kind?.name ?: normalizeUnit(unit)

fun isSameUnitChip(left: String, right: String): Boolean = unitKey(left) == unitKey(right)

// 単位のチップを押したあとの単位。選んでいる重さ・体積のチップをもう一度押すと、g ⇄ kg・ml ⇄ L。
fun unitAfterChip(current: String, chip: String): String =
    if (isSameUnitChip(current, chip)) toggleMeasureUnit(current) ?: current else chip

/**
 * 単位のチップの並び（同じ単位は1回だけ、最大5つ）。Web の shopping-unit-chips.ts と同じ決まり。
 * ① その食材で使った単位 ② カタログの単位 ③ ほかの食材も含めて、よく使う単位 ④ 固定の単位
 */
fun listShoppingUnitChips(itemName: String, memo: ShoppingMemoData): List<String> {
    val nameKey = normalizeIngredientName(itemName)
    val usedUnits = listOf(memo.findItemMemory(itemName)?.unitLabel) +
        memo.conversionMemories.filter { it.nameKey == nameKey }.sortedByDescending { it.usedAt }.map { it.unitLabel }
    val catalogUnits = findIngredientCatalogEntry(itemName)?.let { entry ->
        listOf(entry.usualRetailUnit?.unitLabel) +
            entry.presets.map { it.unitLabel } +
            entry.unitWeights.map { it.unit } +
            quantityData.defaultStockUnitLabels.getValue(entry.stockUnitCode)
    } ?: emptyList()

    return (usedUnits + catalogUnits + frequentUnits(memo.itemMemories) + shoppingData.unitChips.fallbackUnits)
        .filterNotNull()
        .filter { it.isNotBlank() }
        .distinctBy(::unitKey)
        .take(shoppingData.unitChips.max)
        // cc は、選ぶ単位に出さないので ml にする。
        .map { findMeasureUnit(it)?.label ?: it.trim() }
}

// 使った食材の多い順（同じ数なら、新しく使った順）。
private fun frequentUnits(memories: List<ShoppingItemMemory>): List<String?> =
    memories.filter { !it.unitLabel.isNullOrBlank() }
        .groupBy { unitKey(it.unitLabel.orEmpty()) }
        .values
        .sortedWith(compareByDescending<List<ShoppingItemMemory>> { it.size }.thenByDescending { group -> group.maxOf { it.usedAt } })
        .map { group -> group.maxBy { it.usedAt }.unitLabel }
