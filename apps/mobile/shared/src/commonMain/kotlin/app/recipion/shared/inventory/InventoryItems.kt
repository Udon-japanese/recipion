package app.recipion.shared.inventory

import app.recipion.shared.shopping.InventoryTrackingMode
import app.recipion.shared.shopping.StockUnitCode
import kotlinx.serialization.json.Json
import app.recipion.shared.api.gen.InventoryExpiryKind as WireExpiryKind
import app.recipion.shared.api.gen.InventoryListItem as WireInventoryListItem
import app.recipion.shared.api.gen.InventoryLot as WireInventoryLot
import app.recipion.shared.api.gen.InventoryStorage as WireStorage
import app.recipion.shared.api.gen.InventoryTrackingMode as WireTrackingMode

// 在庫の食材。量は、買った（足した）単位ごとのロットで持つ。
data class InventoryItem(
    val id: String,
    // 食材の名前。
    val name: String,
    // ユーザーが付けた呼び名。
    val displayName: String?,
    // 保存したカテゴリ（null なら、名前から推定する）。
    val categoryId: String?,
    val lots: List<InventoryLot>,
    val stockUnitCode: StockUnitCode,
    val stockUnitLabel: String,
    val trackingMode: InventoryTrackingMode,
    // ユーザーが決めた、この食材の保存方法。
    val defaultStorage: InventoryStorage?,
)

data class InventoryLot(
    val id: String,
    val quantity: Double,
    val storage: InventoryStorage?,
    val expiresOn: String?,
    val expiryKind: ExpiryKind?,
    // 期限が、入力した日付ではなく、目安。
    val isExpiryEstimated: Boolean,
    val createdAt: String,
)

// サーバーの応答には、アプリがまだ使わない欄もある。
private val wireJson = Json { ignoreUnknownKeys = true }

// サーバーの応答の JSON を、在庫の一覧にする（形が違えば、例外）。
internal fun decodeInventoryItems(body: String): List<InventoryItem> =
    wireJson.decodeFromString<List<WireInventoryListItem>>(body).map { it.toDomain() }

private fun WireInventoryListItem.toDomain() = InventoryItem(
    id = inventoryItemId,
    name = name,
    displayName = displayName,
    categoryId = categoryId?.value,
    lots = lots.map { it.toDomain() },
    stockUnitCode = when (stockUnitCode) {
        WireInventoryListItem.StockUnitCode.COUNT -> StockUnitCode.Count
        WireInventoryListItem.StockUnitCode.G -> StockUnitCode.Gram
        WireInventoryListItem.StockUnitCode.ML -> StockUnitCode.Milliliter
    },
    stockUnitLabel = stockUnitLabel,
    trackingMode = when (trackingMode) {
        WireTrackingMode.EXACT -> InventoryTrackingMode.Exact
        WireTrackingMode.ESTIMATED -> InventoryTrackingMode.Estimated
        WireTrackingMode.PRESENCE -> InventoryTrackingMode.Presence
    },
    defaultStorage = defaultStorage?.toDomain(),
)

private fun WireInventoryLot.toDomain() = InventoryLot(
    id = id,
    quantity = quantity,
    storage = storage?.toDomain(),
    expiresOn = expiresOn,
    expiryKind = when (expiryKind) {
        WireExpiryKind.USE_BY -> ExpiryKind.UseBy
        WireExpiryKind.BEST_BEFORE -> ExpiryKind.BestBefore
        WireExpiryKind.NONE -> ExpiryKind.None
        null -> null
    },
    isExpiryEstimated = expirySource == WireInventoryLot.ExpirySource.ESTIMATED,
    createdAt = createdAt,
)

private fun WireStorage.toDomain() = when (this) {
    WireStorage.ROOM -> InventoryStorage.Room
    WireStorage.FRIDGE -> InventoryStorage.Fridge
    WireStorage.FREEZER -> InventoryStorage.Freezer
}
