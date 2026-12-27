package app.recipion.shared.shopping

import app.recipion.shared.config.quantityData
import app.recipion.shared.ingredient.convertToStockQuantity
import app.recipion.shared.ingredient.findIngredientCatalogEntry
import app.recipion.shared.ingredient.toInputUnitCode
import app.recipion.shared.ingredient.toMeasuredStockUnit
import app.recipion.shared.quantity.findMeasureUnit
import app.recipion.shared.quantity.formatStockAmount
import app.recipion.shared.quantity.round6
import app.recipion.shared.quantity.toBaseMeasure

/**
 * 食材名と単位から、在庫への換算を決める。決められなければ null（購入の確定で聞く）。Web の infer-inventory-conversion.ts と同じ決まり。
 * カタログにない食材は、重さ・体積の単位だけ決める。
 */
internal fun inferInventoryConversion(name: String, unitLabel: String?): InventoryConversion? {
    val unit = unitLabel?.trim()?.ifEmpty { null }
    val entry = findIngredientCatalogEntry(name)
        ?: return toMeasuredStockUnit(unit)?.let {
            conversion(toInputUnitCode(unit.orEmpty()), it.stockUnitCode, it.perUnit, InventoryTrackingMode.Estimated)
        }
    val stockUnitCode = entry.stockUnitCode
    val stockUnitLabel = quantityData.defaultStockUnitLabels.getValue(stockUnitCode)

    fun result(inputUnitCode: String, perUnit: Double) =
        conversion(inputUnitCode, stockUnitCode, perUnit, entry.defaultTrackingMode)

    // 個は count、g・ml は、単位の文字のまま。
    val sameUnitCode = toInputUnitCode(stockUnitLabel)

    // 有無だけで管理する食材（調味料など）は、量の換算がいらない。
    if (entry.defaultTrackingMode == InventoryTrackingMode.Presence) {
        return result(unit?.let(::toInputUnitCode) ?: sameUnitCode, 1.0)
    }
    if (unit == null) return if (stockUnitCode == StockUnitCode.Count) result(sameUnitCode, 1.0) else null

    val presets = entry.presets.filter { it.unitLabel == unit }.map { it.inventoryConversion }

    // 同じ単位で中身の違うもの（150g の袋と 200g の袋）があれば、決めない。
    if (presets.isNotEmpty()) {
        return presets.first().takeIf { first -> presets.all { it.stockQuantityPerInputUnit == first.stockQuantityPerInputUnit } }
    }
    if (unit == stockUnitLabel) return result(sameUnitCode, 1.0)

    // 「袋」などは、中身の数が分からない。
    if (stockUnitCode == StockUnitCode.Count && unit !in quantityData.countLikeUnits && findMeasureUnit(unit) == null) return null

    return convertToStockQuantity(1.0, unit, stockUnitCode, entry = entry)?.let { result(toInputUnitCode(unit), it) }
}

private fun conversion(inputUnitCode: String, stockUnitCode: StockUnitCode, perUnit: Double, trackingMode: InventoryTrackingMode) =
    InventoryConversion(
        inputUnitCode,
        stockUnitCode,
        quantityData.defaultStockUnitLabels.getValue(stockUnitCode),
        perUnit,
        trackingMode,
    )

// 書くまでもない換算：同じ単位の1対1か、重さ・体積の決まった倍率（1kg＝1000g）。
private fun InventoryConversion.isSelfEvident(): Boolean {
    val stockCode = toInputUnitCode(quantityData.defaultStockUnitLabels.getValue(stockUnitCode))

    if (stockQuantityPerInputUnit == 1.0 && (inputUnitCode == stockCode || inputUnitCode == stockUnitLabel)) return true

    val input = findMeasureUnit(inputUnitCode)?.let { toBaseMeasure(inputUnitCode) } ?: return false

    return toBaseMeasure(stockCode)?.kind == input.kind && stockQuantityPerInputUnit == input.perUnit
}

// 在庫での量の合計（「600g」。目安なら「約600g」）。書くまでもない換算と、有無だけで管理する食材は null。
fun convertedAmountLabel(quantity: Double, conversion: InventoryConversion?): String? {
    if (conversion == null || conversion.trackingMode == InventoryTrackingMode.Presence || conversion.isSelfEvident()) return null

    val amount = round6(quantity * conversion.stockQuantityPerInputUnit)

    return (if (conversion.isApproximate == true) "約" else "") +
        formatStockAmount(amount, conversion.stockUnitCode, conversion.stockUnitLabel)
}
