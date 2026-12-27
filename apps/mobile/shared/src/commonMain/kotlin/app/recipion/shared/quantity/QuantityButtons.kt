package app.recipion.shared.quantity

import app.recipion.shared.config.QuantityData
import app.recipion.shared.config.quantityData

// 量の欄のボタン。Web の quantity-buttons.ts と同じ決まり。

// 押すと、欄を text にするボタン。
data class QuantityPreset(val label: String, val text: String)

internal fun quantityButtonsOf(unitLabel: String?): QuantityData.QuantityButtons? =
    quantityData.quantityButtons[unitLabel?.trim()?.lowercase()]

// 量の欄の、はじめの値。足すボタンがある単位（g・ml）は空（1 に足すと、51 になってしまう）。
internal fun initialQuantityInput(unitLabel: String?): String =
    if (quantityButtonsOf(unitLabel)?.add.isNullOrEmpty()) "1" else ""

internal fun formatQuantityInput(quantity: Double): String = formatQuantity(quantity, allowFractions = false, grouping = false)

// 足すボタンを押したあとの、欄の文字（読めない値は 0 として足す）。
internal fun addToQuantityInput(current: String, amount: Double): String =
    formatQuantityInput((parseQuantityInput(current) ?: 0.0) + amount)

// 今ある量の「半分・1/3・1/4」。端数を使う単位だけ。きれいな分数にならない量は出さない。
internal fun shareQuantityPresets(available: Double, unitLabel: String?): List<QuantityPreset> {
    if (available <= 0 || quantityButtonsOf(unitLabel)?.set.isNullOrEmpty()) return emptyList()

    return quantityData.shares
        .map { QuantityPreset(it.label, formatQuantity(available / it.divisor, grouping = false)) }
        .filter { '.' !in it.text }
}
