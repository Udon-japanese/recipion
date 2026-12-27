package app.recipion.shared.quantity

import app.recipion.shared.config.quantityData
import app.recipion.shared.text.foldText

enum class MeasureKind { Weight, Volume }

private val measures = mapOf(
    MeasureKind.Weight to quantityData.measures.weight,
    MeasureKind.Volume to quantityData.measures.volume,
)

// label は、選ぶ単位に出す文字（g・kg・ml・L）、counterpart は、対になる単位の文字。
internal data class MeasureUnit(val kind: MeasureKind, val isLarger: Boolean, val label: String, val counterpart: String)

internal fun findMeasureUnit(unit: String?): MeasureUnit? {
    val normalized = foldText(unit ?: return null)

    return measures.firstNotNullOfOrNull { (kind, measure) ->
        when (normalized) {
            in measure.baseAliases -> MeasureUnit(kind, isLarger = false, measure.base, measure.larger)
            in measure.largerAliases -> MeasureUnit(kind, isLarger = true, measure.larger, measure.base)
            else -> null
        }
    }
}

// 1000 倍の単位を、基本の単位にする（kg → g、L → ml）。ほかの単位は、そのまま。
internal fun toBaseMeasureUnit(unit: String): String = findMeasureUnit(unit)?.takeIf { it.isLarger }?.counterpart ?: unit

// 重さ・体積の単位1つが、基本の単位（g・ml）でいくつか。大さじ・カップなど、料理の計量の単位も読む。ほかの単位は null。
internal data class BaseMeasure(val kind: MeasureKind, val perUnit: Double)

internal fun toBaseMeasure(unit: String?): BaseMeasure? {
    findMeasureUnit(unit)?.let {
        return BaseMeasure(it.kind, if (it.isLarger) quantityData.largerMeasureFactor.toDouble() else 1.0)
    }

    return quantityData.cookingVolumes[foldText(unit.orEmpty())]?.let { BaseMeasure(MeasureKind.Volume, it) }
}

// 単位をもう一度押したときの、次の単位（g ⇄ kg、ml・cc → L → ml）。対がなければ null。
fun toggleMeasureUnit(unit: String?): String? = findMeasureUnit(unit)?.counterpart
