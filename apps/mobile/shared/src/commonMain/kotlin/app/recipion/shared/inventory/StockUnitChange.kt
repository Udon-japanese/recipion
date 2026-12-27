package app.recipion.shared.inventory

import app.recipion.shared.config.inventoryData
import app.recipion.shared.config.quantityData
import app.recipion.shared.ingredient.IngredientCatalogEntry
import app.recipion.shared.ingredient.convertToStockQuantity
import app.recipion.shared.ingredient.findIngredientCatalogEntry
import app.recipion.shared.quantity.formatQuantity
import app.recipion.shared.quantity.parseQuantityInput
import app.recipion.shared.shopping.StockUnitCode
import kotlinx.serialization.Serializable
import kotlin.math.roundToLong

// 在庫の単位の選び方と、変え方。Web の list-stock-unit-options.ts・estimate-stock-unit-quantity.ts と同じ決まり。

// POST /api/v1/inventory/items/stock-unit
@Serializable
data class ChangeStockUnit(
    val inventoryItemId: String,
    val stockUnitCode: StockUnitCode,
    val stockUnitLabel: String,
    // 新しい単位での、ロットごとの量。ないロットは、サーバーが換算する。
    val lotQuantities: List<LotAllocation>,
) : InventoryItemChange

private fun defaultUnit(code: StockUnitCode) = StockUnit(code, quantityData.defaultStockUnitLabels.getValue(code))

internal val weightUnit: StockUnit = defaultUnit(StockUnitCode.Gram)

internal val IngredientCatalogEntry.standardUnit: StockUnit get() = defaultUnit(stockUnitCode)

// カタログの食材の単位は、カタログにあるものだけ。
internal fun allowsCustomStockUnit(name: String): Boolean = findIngredientCatalogEntry(name) == null

internal fun customUnitLabelError(label: String): String? = inventoryData.maxStockUnitLabelLength
    .takeIf { label.trim().length > it }
    ?.let { "単位の呼び名は${it}文字までで入力してください" }

internal fun listStockUnits(name: String): List<StockUnit> {
    val entry = findIngredientCatalogEntry(name)
    val volume = defaultUnit(StockUnitCode.Milliliter)

    if (entry == null) {
        return listOf(weightUnit, volume) + inventoryData.registration.commonCountLabels.map { StockUnit(StockUnitCode.Count, it) }
    }

    val standard = entry.standardUnit
    val counts = entry.unitWeights.map { StockUnit(StockUnitCode.Count, it.unit) }

    return listOfNotNull(
        weightUnit.takeIf { standard == weightUnit || entry.density != null || counts.isNotEmpty() },
        volume.takeIf { standard == volume || entry.density != null },
    ) + (counts + listOfNotNull(standard.takeUnless { it.isMeasured })).distinct()
}

// 欄に入れておく目安（いまの量を、新しい単位に換算したもの）。換算できなければ空。
internal fun estimateStockUnitQuantity(name: String, quantity: Double, from: StockUnit, to: StockUnit): String {
    val converted = convertToStockQuantity(quantity, from.label, to.code, to.label, findIngredientCatalogEntry(name)) ?: return ""
    val rounded = when {
        !to.isMeasured -> converted
        converted >= 10 -> converted.roundToLong().toDouble()
        else -> (converted * 10).roundToLong() / 10.0
    }

    return formatQuantity(rounded, allowFractions = !to.isMeasured, grouping = false)
}

// 選んだ単位。null は「その他」（呼び名を自分で決める）。
fun InventoryItem.unitForm(): InventoryItemForm.ChangeUnit = listStockUnits(name).filter { it != stockUnit }.let { options ->
    InventoryItemForm.ChangeUnit(this, options, allowsCustom = allowsCustomStockUnit(name)).choose(options.firstOrNull())
}

internal fun InventoryItemForm.ChangeUnit.toResult(): InventoryItemFormResult {
    val error = when {
        chosen != null -> null
        !allowsCustom -> "ほかに選べる単位がありません"
        customLabel.isBlank() -> "単位の呼び名を入力してください"
        else -> customUnitLabelError(customLabel)
    }
    val unit = unit ?: item.stockUnit

    if (error != null) return InventoryItemFormResult.Invalid(error)
    if (unit == item.stockUnit) return InventoryItemFormResult.Invalid("いまの単位（${unit.label}）と同じです")

    val quantities = item.lots.mapNotNull { lot ->
        val text = quantities[lot.id].orEmpty()

        if (text.isBlank()) return@mapNotNull null

        LotAllocation(lot.id, parseQuantityInput(text) ?: return InventoryItemFormResult.Invalid(quantityData.errorMessages.unreadable))
    }

    return InventoryItemFormResult.Valid(ChangeStockUnit(item.id, unit.code, unit.label, quantities))
}
