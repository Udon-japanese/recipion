package app.recipion.shared.inventory

import app.recipion.shared.config.inventoryData
import app.recipion.shared.ingredient.isSameIngredient
import kotlin.math.roundToInt

// 期限の目安に使う、この人の食材ごとの決めごと。カタログより優先する。
data class PersonalExpiry(
    // 前に入れた期限から覚えた、買った日からの日数。
    val learnedDays: Int? = null,
    // 在庫の食材に決めた、期限の種類と保存方法。
    val defaultKind: ExpiryKind? = null,
    val defaultStorage: InventoryStorage? = null,
)

internal fun personalExpiryOf(item: InventoryItem?, learnedDays: Int?) =
    PersonalExpiry(learnedDays, item?.defaultExpiryKind, item?.defaultStorage)

// 同じ食材（別名も）を探す。できあがり（作り置き）は、同じ名前の材料とは別のもの。
internal fun List<InventoryItem>.findIngredient(name: String): InventoryItem? = find { !it.isDish && isSameIngredient(it.name, name) }

// 次の目安のために覚える日数。覚えないものは null。Web の expiry-hints-storage.ts と同じ決まり。
internal fun InventoryLotInput.daysToLearn(): Int? {
    // 冷凍の日数は、冷蔵・常温の目安には使えない。
    if (expiresOn == null || expirySource != ExpirySource.Entered || storage == InventoryStorage.Freezer) return null

    return daysBetween(acquiredOn, expiresOn).takeIf { it in 0..inventoryData.learnedExpiry.maxDays }
}

// 覚えた日数の中央値。
internal fun learnedDaysOf(days: List<Int>): Int? {
    if (days.isEmpty()) return null

    val sorted = days.sorted()

    return ((sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2]) / 2.0).roundToInt()
}
