package app.recipion.shared.inventory

import app.recipion.shared.config.inventoryData
import app.recipion.shared.ingredient.findIngredientCatalogEntry
import app.recipion.shared.itemcategory.itemCategories
import app.recipion.shared.shopping.InventoryConversion
import app.recipion.shared.shopping.InventoryTrackingMode
import app.recipion.shared.shopping.ShoppingItem
import app.recipion.shared.shopping.StockUnitCode
import app.recipion.shared.shopping.randomRecordId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@Serializable
enum class InventoryStorage {
    @SerialName("room")
    Room,

    @SerialName("fridge")
    Fridge,

    @SerialName("freezer")
    Freezer,
}

@Serializable
enum class ExpiryKind {
    @SerialName("use-by")
    UseBy,

    @SerialName("best-before")
    BestBefore,

    @SerialName("none")
    None,
}

@Serializable
enum class ExpirySource {
    @SerialName("estimated")
    Estimated,
}

// 在庫へ送る購入（POST /api/v1/inventory/purchases。Web の RecordInventoryPurchaseInput と同じ形）。
// 既定値の null を持つ欄は、null のとき書き出さない。
@Serializable
data class InventoryPurchase(
    // 同じ取引 ID は、何度送っても、サーバーは1回だけ足す。
    val transactionId: String,
    val shoppingItemId: String,
    val ingredientName: String,
    val inputQuantity: Double,
    val inputUnitCode: String,
    val stockUnitCode: StockUnitCode,
    val stockUnitLabel: String,
    val stockQuantityPerInputUnit: Double,
    val trackingMode: InventoryTrackingMode,
    val categoryId: String?,
    val lot: InventoryLotInput,
)

@Serializable
data class InventoryLotInput(
    val acquiredOn: String,
    val expiresOn: String? = null,
    val expiryKind: ExpiryKind? = null,
    val expirySource: ExpirySource? = null,
    val storage: InventoryStorage? = null,
)

private val JAPAN_OFFSET = 9.hours

// 日付（YYYY-MM-DD）は、日本時間で数える。
@OptIn(ExperimentalTime::class)
internal fun japanDateOf(now: String): String = (Instant.parse(now) + JAPAN_OFFSET).toString().take(DATE_LENGTH)

@OptIn(ExperimentalTime::class)
internal fun addDays(date: String, days: Int): String = (Instant.parse("${date}T00:00:00Z") + days.days).toString().take(DATE_LENGTH)

// from から to までの日数。
@OptIn(ExperimentalTime::class)
internal fun daysBetween(from: String, to: String): Int =
    (Instant.parse("${to}T00:00:00Z") - Instant.parse("${from}T00:00:00Z")).inWholeDays.toInt()

private const val DATE_LENGTH = 10

// 購入の確定で、在庫へ送る中身を作る（買った日は、確定した日）。
internal fun createInventoryPurchase(
    item: ShoppingItem,
    conversion: InventoryConversion,
    now: String,
    createId: () -> String = ::randomRecordId,
): InventoryPurchase =
    InventoryPurchase(
        transactionId = createId(),
        shoppingItemId = item.id,
        ingredientName = item.name,
        inputQuantity = item.quantity,
        inputUnitCode = conversion.inputUnitCode,
        stockUnitCode = conversion.stockUnitCode,
        stockUnitLabel = conversion.stockUnitLabel,
        stockQuantityPerInputUnit = conversion.stockQuantityPerInputUnit,
        trackingMode = conversion.trackingMode,
        categoryId = item.categoryId,
        lot = estimateLot(item.name, item.categoryId, acquiredOn = japanDateOf(now)),
    )

/**
 * 買ったものの、保存方法と期限の目安。Web の build-expiry-prefill.ts・estimate-lot-expiry.ts の、初期の設定（確実なものだけ）と同じ決まり。
 * 印字の日付がある食材は、買った日から数えるとずれやすいので、常温で長くもつ保存食だけに付ける。
 */
internal fun estimateLot(name: String, categoryId: String?, acquiredOn: String): InventoryLotInput {
    val expiry = findIngredientCatalogEntry(name)?.expiry
    val categoryStorage = itemCategories.find { it.id == categoryId }?.storage
    val lot = InventoryLotInput(acquiredOn, storage = categoryStorage)

    if (expiry == null) return lot

    val storage = categoryStorage ?: expiry.defaultStorage
    val days = when {
        storage == null -> null
        storage == InventoryStorage.Freezer || !expiry.hasPrintedDate -> expiry.shelfLifeDays[storage]
        else -> expiry.typicalRemainingDays?.takeIf {
            storage == InventoryStorage.Room && expiry.kind == ExpiryKind.BestBefore && it >= inventoryData.longLifePantryDays
        }
    }

    return if (days == null) {
        // 日付がないときの種類は、「なし」だけが意味を持つ。
        lot.copy(expiryKind = expiry.kind.takeIf { it == ExpiryKind.None })
    } else {
        lot.copy(
            expiresOn = addDays(acquiredOn, days),
            expiryKind = expiry.kind ?: ExpiryKind.None,
            expirySource = ExpirySource.Estimated,
        )
    }
}
