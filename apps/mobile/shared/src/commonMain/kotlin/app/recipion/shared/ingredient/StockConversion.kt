package app.recipion.shared.ingredient

import app.recipion.shared.config.quantityData
import app.recipion.shared.quantity.MeasureKind
import app.recipion.shared.quantity.findMeasureUnit
import app.recipion.shared.quantity.round6
import app.recipion.shared.quantity.toBaseMeasure
import app.recipion.shared.shopping.StockUnitCode

private const val REPRESENTATIVE_SIZE = "中"

// 買った単位の呼び名から、換算の inputUnitCode を作る。
internal fun toInputUnitCode(unit: String): String = quantityData.inputUnitCodes[unit.lowercase()] ?: unit

internal data class MeasuredStockUnit(val stockUnitCode: StockUnitCode, val perUnit: Double)

// 重さ・体積の単位（g・kg・ml・cc・L）で買ったときの、在庫の単位と、1単位あたりの量。料理の計量の単位や、ほかの単位は null。
internal fun toMeasuredStockUnit(unitLabel: String?): MeasuredStockUnit? {
    if (findMeasureUnit(unitLabel) == null) return null

    return toBaseMeasure(unitLabel)?.let {
        MeasuredStockUnit(if (it.kind == MeasureKind.Weight) StockUnitCode.Gram else StockUnitCode.Milliliter, it.perUnit)
    }
}

// 1つあたりの重さ。サイズの指定がなければ、中サイズ、なければ最初の定義。
private fun List<IngredientCatalogEntry.UnitWeight>.representativeGrams(): Double? =
    (find { it.size == REPRESENTATIVE_SIZE } ?: firstOrNull())?.grams

private fun IngredientCatalogEntry.gramsPer(unit: String?): Double? =
    unitWeights.filter { it.unit == unit }.representativeGrams()

// 個数の在庫の、1つ分の重さ。呼び名（本・玉・枚など）に合う重さがなければ、代表の重さ。
private fun IngredientCatalogEntry.gramsPerStockUnit(stockUnitLabel: String?): Double? =
    stockUnitLabel?.takeIf { it != quantityData.genericCountUnit }?.let(::gramsPer) ?: unitWeights.representativeGrams()

/**
 * 分量を、在庫の単位に換算する。換算できなければ null。Web の convert-to-stock-quantity.ts と同じ決まり。
 * 重さ・体積・個数をまたぐ換算は、カタログ（密度・1個の重さ）があるときだけ。
 */
internal fun convertToStockQuantity(
    quantity: Double,
    unitLabel: String?,
    stockUnitCode: StockUnitCode,
    stockUnitLabel: String? = null,
    entry: IngredientCatalogEntry? = null,
): Double? {
    if (!quantity.isFinite() || quantity <= 0) return null

    val measure = toBaseMeasure(unitLabel)
        ?: return convertCount(quantity, unitLabel?.trim()?.lowercase(), stockUnitCode, stockUnitLabel, entry)?.let(::round6)
    val amount = quantity * measure.perUnit
    val gramsPerMl = entry?.density?.gramsPerMl

    val converted = if (measure.kind == MeasureKind.Weight) {
        when (stockUnitCode) {
            StockUnitCode.Gram -> amount
            StockUnitCode.Milliliter -> gramsPerMl?.let { amount / it }
            StockUnitCode.Count -> entry?.gramsPerStockUnit(stockUnitLabel)?.let { amount / it }
        }
    } else {
        val grams = gramsPerMl?.let { amount * it }

        when (stockUnitCode) {
            StockUnitCode.Milliliter -> amount
            StockUnitCode.Gram -> grams
            StockUnitCode.Count -> entry?.gramsPerStockUnit(stockUnitLabel)?.let { perUnit -> grams?.div(perUnit) }
        }
    }

    return converted?.let(::round6)
}

private fun convertCount(
    count: Double,
    unit: String?,
    stockUnitCode: StockUnitCode,
    stockUnitLabel: String?,
    entry: IngredientCatalogEntry?,
): Double? =
    when (stockUnitCode) {
        StockUnitCode.Milliliter -> null
        StockUnitCode.Gram -> entry?.gramsPer(unit)?.let { count * it }
        StockUnitCode.Count -> {
            val generic = quantityData.genericCountUnit

            // 数え方が同じか、どちらかが総称（個）・指定なしなら、そのままの数。違うなら（本と枚など）、重さを通す。
            if (unit.isNullOrEmpty() || stockUnitLabel.isNullOrEmpty() || unit == stockUnitLabel || unit == generic || stockUnitLabel == generic) {
                count
            } else {
                entry?.gramsPer(stockUnitLabel)?.let { to -> entry.gramsPer(unit)?.let { from -> count * from / to } }
            }
        }
    }
