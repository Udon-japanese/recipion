package app.recipion.shared.quantity

import app.recipion.shared.config.quantityData
import app.recipion.shared.text.normalizeNfkc

enum class MeasureKind { Weight, Volume }

private val measures = mapOf(
    MeasureKind.Weight to quantityData.measures.weight,
    MeasureKind.Volume to quantityData.measures.volume,
)

// 全角半角・大文字小文字の違いをそろえた単位。
internal fun normalizeUnit(unit: String): String = normalizeNfkc(unit).trim().lowercase()

// label は、選ぶ単位に出す文字（g・kg・ml・L）、counterpart は、対になる単位の文字。
internal data class MeasureUnit(val kind: MeasureKind, val isLarger: Boolean, val label: String, val counterpart: String)

internal fun findMeasureUnit(unit: String?): MeasureUnit? {
    val normalized = normalizeUnit(unit ?: return null)

    return measures.firstNotNullOfOrNull { (kind, measure) ->
        when (normalized) {
            in measure.baseAliases -> MeasureUnit(kind, isLarger = false, measure.base, measure.larger)
            in measure.largerAliases -> MeasureUnit(kind, isLarger = true, measure.larger, measure.base)
            else -> null
        }
    }
}

// 単位をもう一度押したときの、次の単位（g ⇄ kg、ml・cc → L → ml）。対がなければ null。
fun toggleMeasureUnit(unit: String?): String? = findMeasureUnit(unit)?.counterpart
