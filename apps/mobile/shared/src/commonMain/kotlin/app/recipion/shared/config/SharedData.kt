package app.recipion.shared.config

import app.recipion.shared.shopping.StockUnitCode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class AuthData(
    val otpLength: Int,
    val otpExpiresInSeconds: Int,
    val otpResendCooldownSeconds: Int,
    val rateLimitedCode: String,
    val errorMessagesByCode: Map<String, String>,
    val fallbackErrorMessage: String,
)

internal val authData: AuthData = Json.decodeFromString(AUTH_JSON)

@Serializable
internal data class QuantityData(
    val measures: Measures,
    val largerMeasureFactor: Int,
    // 料理の計量の単位が、何 ml か。
    val cookingVolumes: Map<String, Double>,
    val genericCountUnit: String,
    val countLikeUnits: Set<String>,
    val inputUnitCodes: Map<String, String>,
    val vulgarFractions: Map<String, String>,
    val fractionDenominators: List<Int>,
    val defaultStockUnitLabels: Map<StockUnitCode, String>,
    val errorMessages: ErrorMessages,
) {
    @Serializable
    data class Measures(val weight: Measure, val volume: Measure)

    // larger は、base の largerMeasureFactor 倍の単位。aliases は、その単位として読む書き方（小文字）。
    @Serializable
    data class Measure(val base: String, val larger: String, val baseAliases: List<String>, val largerAliases: List<String>)

    @Serializable
    data class ErrorMessages(val unreadable: String, val notPositive: String)
}

internal val quantityData: QuantityData = Json.decodeFromString(QUANTITY_JSON)

@Serializable
internal data class ShoppingData(
    // 名前と単位の文字数の上限。
    val maxNameLength: Int,
    val sync: Sync,
    val unitChips: UnitChips,
    val maxConversionMemoriesPerItem: Int,
    val purchaseAmount: PurchaseAmount,
    val stores: Stores,
    val branches: Branches,
    val errorMessages: ErrorMessages,
) {
    @Serializable
    data class Sync(val maxPushRecords: Int, val maxPushRounds: Int, val maxUnackedChangeIds: Int)

    @Serializable
    data class UnitChips(val max: Int, val fallbackUnits: List<String>)

    // 購入の確定で、在庫に入れる量を聞く欄。
    @Serializable
    data class PurchaseAmount(val countUnits: List<String>, val errorMessages: PurchaseAmountErrorMessages)

    @Serializable
    data class PurchaseAmountErrorMessages(val unitRequired: String, val quantityRequired: String)

    @Serializable
    data class Stores(val max: Int, val maxNameLength: Int, val errorMessages: StoreErrorMessages)

    @Serializable
    data class Branches(
        val max: Int,
        val maxConditionLength: Int,
        val maxLabelLength: Int,
        val defaultCondition: String,
        val errorMessages: BranchErrorMessages,
    )

    @Serializable
    data class BranchErrorMessages(
        val conditionRequired: String,
        val conditionTooLong: String,
        val labelTooLong: String,
        val tooMany: String,
    )

    @Serializable
    data class StoreErrorMessages(
        val nameRequired: String,
        val nameTooLong: String,
        val duplicate: String,
        val tooMany: String,
    )

    @Serializable
    data class ErrorMessages(val nameRequired: String)
}

internal val shoppingData: ShoppingData = Json.decodeFromString(SHOPPING_JSON)

@Serializable
internal data class ApiErrorsData(val accountErrorCodes: Set<String>, val serverErrorCodes: Set<String>)

internal val apiErrorsData: ApiErrorsData = Json.decodeFromString(API_ERRORS_JSON)

@Serializable
internal data class InventoryData(val longLifePantryDays: Int, val purchaseSyncMessages: PurchaseSyncMessages) {
    @Serializable
    data class PurchaseSyncMessages(val offline: String, val account: String, val server: String, val rejected: String)
}

internal val inventoryData: InventoryData = Json.decodeFromString(INVENTORY_JSON)

// 文言の {max} に、上限を入れる。
internal fun String.withMax(max: Int): String = replace("{max}", max.toString())
