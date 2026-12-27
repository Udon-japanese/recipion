package app.recipion.shared.inventory

import app.recipion.shared.shopping.InventoryConversion
import app.recipion.shared.shopping.InventoryTrackingMode
import app.recipion.shared.shopping.ShoppingItem
import app.recipion.shared.shopping.StockUnitCode
import app.recipion.shared.shopping.isoTimestampNow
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
    @SerialName("entered")
    Entered,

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
    val purchaseUnit: PurchaseUnit? = null,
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

fun todayInJapan(): String = japanDateOf(isoTimestampNow())

// カレンダーは、日付を、UTC の0時のミリ秒で持つ。
@OptIn(ExperimentalTime::class)
fun dateToUtcMillis(date: String): Long = Instant.parse("${date}T00:00:00Z").toEpochMilliseconds()

@OptIn(ExperimentalTime::class)
fun dateOfUtcMillis(millis: Long): String = Instant.fromEpochMilliseconds(millis).toString().take(DATE_LENGTH)

// 購入の確定で、在庫へ送る中身を作る（買った日は、確定した日）。
internal fun createInventoryPurchase(
    item: ShoppingItem,
    conversion: InventoryConversion,
    now: String,
    personal: PersonalExpiry = PersonalExpiry(),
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
        lot = japanDateOf(now).let { today -> estimateExpiry(item.name, item.categoryId, acquiredOn = today, personal).toLot(acquiredOn = today) },
    )
