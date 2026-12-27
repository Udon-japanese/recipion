package app.recipion.shared.inventory

import app.recipion.shared.config.inventoryListData
import app.recipion.shared.ingredient.findIngredientCatalogEntry
import app.recipion.shared.itemcategory.inferItemCategory
import app.recipion.shared.itemcategory.itemCategories
import app.recipion.shared.quantity.formatStockAmount
import app.recipion.shared.quantity.round6
import app.recipion.shared.shopping.InventoryTrackingMode
import app.recipion.shared.shopping.StockUnitCode
import app.recipion.shared.text.compareJapanese
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// 在庫の置き場所と、一覧の1行（Web の inventory-fridge.ts・describe-inventory-tile.ts と同じ決まり）。

@Serializable
enum class InventoryZone {
    @SerialName("fridge")
    Fridge,

    @SerialName("door")
    Door,

    @SerialName("vegetable")
    Vegetable,

    @SerialName("freezer")
    Freezer,

    @SerialName("table")
    Table,
}

val InventoryZone.label: String get() = inventoryListData.zones.first { it.id == this }.label

@Serializable
enum class ExpiryLevel {
    @SerialName("expired")
    Expired,

    @SerialName("soon")
    Soon,

    @SerialName("near")
    Near,
}

// 行に出す、近い期限の札。
data class ExpiryBadge(
    val expiresOn: String,
    val daysLeft: Int,
    val level: ExpiryLevel,
    val kind: ExpiryKind?,
    val isEstimated: Boolean,
    // 「期限切れ」「今日」「明日」「3日」。
    val text: String,
)

// 一覧の1行。同じ食材でも、置き場所ごとに分かれる（牛乳が冷蔵と冷凍にあれば、2行）。
data class InventoryTile(
    val itemId: String,
    val zone: InventoryZone,
    val name: String,
    val ingredientName: String,
    val categoryId: String?,
    // この場所にあるロットの合計。
    val quantity: Double,
    val trackingMode: InventoryTrackingMode,
    val stockUnitCode: StockUnitCode,
    val stockUnitLabel: String,
    val expiry: ExpiryBadge?,
    // 並べ替えに使う、いちばん近い期限・読み仮名・いちばん新しく入れた日時。
    val expiresOn: String?,
    val reading: String,
    val addedAt: String?,
) {
    val key: String get() = "$itemId:$zone"

    val isOutOfStock: Boolean get() = quantity <= 0
}

// 冷凍→冷凍室、常温→机の上。ここから冷蔵（不明も）で、有無だけ→ドア、野菜・果物→野菜室、ほか→冷蔵室。
private fun zoneOf(trackingMode: InventoryTrackingMode, storage: InventoryStorage?, isProduce: Boolean): InventoryZone = when {
    storage == InventoryStorage.Freezer -> InventoryZone.Freezer
    storage == InventoryStorage.Room -> InventoryZone.Table
    trackingMode == InventoryTrackingMode.Presence -> InventoryZone.Door
    storage == InventoryStorage.Fridge && isProduce -> InventoryZone.Vegetable
    else -> InventoryZone.Fridge
}

private fun expiryBadgeOf(lot: InventoryLot, expiresOn: String, today: String): ExpiryBadge? {
    val daysLeft = daysBetween(today, expiresOn)
    val level = inventoryListData.expiryLevels.find { daysLeft <= it.maxDays }?.level ?: return null
    val texts = inventoryListData.expiryBadgeTexts
    val text = when {
        level == ExpiryLevel.Expired -> texts.expired
        daysLeft == 0 -> texts.today
        daysLeft == 1 -> texts.tomorrow
        else -> texts.days.replace("{days}", "$daysLeft")
    }

    return ExpiryBadge(expiresOn, daysLeft, level, lot.expiryKind, lot.isExpiryEstimated, text)
}

// 食材を、置き場所ごとの行にする。ロットのない食材も、保存方法の初期値で決まる場所に1行出す。
internal fun InventoryItem.toTiles(today: String): List<InventoryTile> {
    val catalog = findIngredientCatalogEntry(name)
    val category = categoryId ?: inferItemCategory(name)
    val fallbackStorage = itemCategories.find { it.id == category }?.storage ?: defaultStorage ?: catalog?.expiry?.defaultStorage
    val isProduce = catalog?.categoryId == "produce"
    val lotsByZone = lots.filter { it.quantity > 0 }
        .groupBy { zoneOf(trackingMode, it.storage ?: fallbackStorage, isProduce) }
        .ifEmpty { mapOf(zoneOf(trackingMode, fallbackStorage, isProduce) to emptyList()) }

    return lotsByZone.map { (zone, lots) ->
        val nearest = lots.filter { it.expiresOn != null }.minByOrNull { it.expiresOn.orEmpty() }

        InventoryTile(
            itemId = id,
            zone = zone,
            name = displayName ?: name,
            ingredientName = name,
            categoryId = category,
            quantity = lots.totalQuantity,
            trackingMode = trackingMode,
            stockUnitCode = stockUnitCode,
            stockUnitLabel = stockUnitLabel,
            expiry = nearest?.expiresOn?.let { expiryBadgeOf(nearest, it, today) },
            expiresOn = nearest?.expiresOn,
            // 呼び名は、読み仮名が分からないので、そのまま使う。
            reading = displayName ?: catalog?.reading ?: name,
            addedAt = lots.maxOfOrNull { it.createdAt },
        )
    }
}

// 期限の近い順（期限なしは最後）、同じなら読み仮名の順。
internal val byExpiry: Comparator<InventoryTile> =
    compareBy<InventoryTile, String?>(nullsLast(naturalOrder())) { it.expiresOn }
        .then { a, b -> compareJapanese(a.reading, b.reading) }

// 1つの場所の中の並び：期限の近い順。有無だけ（ドア）は、読み仮名の順のまま。
internal val inZone: Comparator<InventoryTile> = Comparator { a, b ->
    if (a.zone == InventoryZone.Door) compareJapanese(a.reading, b.reading) else byExpiry.compare(a, b)
}

// 「約 3個」「250g」「あり」。
fun InventoryTile.quantityLabel(): String = stockQuantityLabel(quantity, trackingMode, stockUnitCode, stockUnitLabel)

internal fun stockQuantityLabel(
    quantity: Double,
    trackingMode: InventoryTrackingMode,
    stockUnitCode: StockUnitCode,
    stockUnitLabel: String,
): String = when (trackingMode) {
    InventoryTrackingMode.Presence -> if (quantity > 0) "あり" else "なし"
    InventoryTrackingMode.Estimated -> "約 ${formatStockAmount(quantity, stockUnitCode, stockUnitLabel)}"
    InventoryTrackingMode.Exact -> formatStockAmount(quantity, stockUnitCode, stockUnitLabel)
}

private val spokenUnitPattern = Regex("([0-9])(kg|g|ml|L)$")

// 読み上げる名前：食材名、量、場所、期限（札が出ているときだけ）。
fun InventoryTile.spokenLabel(): String {
    val quantity = quantityLabel().replace(spokenUnitPattern) { match ->
        match.groupValues[1] + inventoryListData.spokenUnits.getValue(match.groupValues[2])
    }

    return (listOf(name, quantity, zone.label) + expiry?.spokenParts().orEmpty()).joinToString("、")
}

private fun ExpiryBadge.spokenParts(): List<String> {
    if (level == ExpiryLevel.Expired) return listOf(text)

    val kindLabel = kind?.takeIf { it != ExpiryKind.None }?.let { inventoryListData.expiryKindLabels[it] } ?: "期限"
    val (_, month, day) = expiresOn.split("-").map { it.toInt() }

    return listOf("$kindLabel ${month}月${day}日", if (daysLeft == 0) "今日まで" else "あと${daysLeft}日")
}

// 「早めに使う」に出す期限（「今日まで」「あと3日」「期限切れ」）。
fun ExpiryBadge.useSoonLabel(): String = when {
    level == ExpiryLevel.Expired -> text
    daysLeft <= 1 -> "${text}まで"
    else -> "あと${daysLeft}日"
}
