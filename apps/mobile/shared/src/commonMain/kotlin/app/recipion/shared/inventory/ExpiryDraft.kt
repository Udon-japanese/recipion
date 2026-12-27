package app.recipion.shared.inventory

import app.recipion.shared.config.inventoryData
import app.recipion.shared.config.inventoryListData
import app.recipion.shared.ingredient.findIngredientCatalogEntry
import app.recipion.shared.itemcategory.itemCategories

// 期限と保存方法の入力。Web の build-expiry-prefill.ts と同じ決まり。
data class ExpiryDraft(
    val expiresOn: String? = null,
    val kind: ExpiryKind? = null,
    val storage: InventoryStorage? = null,
    // 日付が、入れたものではなく、目安。
    val isEstimated: Boolean = false,
) {
    fun withDate(expiresOn: String?) = copy(expiresOn = expiresOn, isEstimated = false)

    // 選んでいるものをもう一度押すと、外れる。
    fun toggleStorage(storage: InventoryStorage) = copy(storage = storage.takeIf { it != this.storage })

    fun toggleKind(kind: ExpiryKind) = copy(kind = kind.takeIf { it != this.kind })

    // 保存方法と期限の種類（「冷蔵・賞味期限」）。
    val detailsLabel: String
        get() = listOfNotNull(storage?.let(inventoryListData.storageLabels::get), kind?.let(inventoryListData.expiryKindLabels::get))
            .joinToString("・")
            .ifEmpty { "未設定" }

    internal fun toLot(acquiredOn: String, purchaseUnit: PurchaseUnit? = null) = InventoryLotInput(
        acquiredOn = acquiredOn,
        expiresOn = expiresOn,
        // 日付がないときの種類は、「なし」だけが意味を持つ。
        expiryKind = kind.takeIf { expiresOn != null || it == ExpiryKind.None },
        expirySource = expiresOn?.let { if (isEstimated) ExpirySource.Estimated else ExpirySource.Entered },
        storage = storage,
        purchaseUnit = purchaseUnit,
    )
}

val storageOptions: List<Pair<InventoryStorage, String>> get() = inventoryListData.storageLabels.toList()

val expiryKindOptions: List<Pair<ExpiryKind, String>> get() = inventoryListData.expiryKindLabels.toList()

/**
 * 保存方法と期限の目安。Web の build-expiry-prefill.ts・estimate-lot-expiry.ts の、初期の設定（確実なものだけ）と同じ決まり。
 * 印字の日付がある食材は、買った日から数えるとずれやすいので、自分が前に入れた日数があるときと、常温で長くもつ保存食だけに付ける。
 */
internal fun estimateExpiry(name: String, categoryId: String?, acquiredOn: String, personal: PersonalExpiry = PersonalExpiry()): ExpiryDraft {
    val expiry = findIngredientCatalogEntry(name)?.expiry
    val categoryStorage = itemCategories.find { it.id == categoryId }?.storage
    val storage = categoryStorage ?: personal.defaultStorage ?: expiry?.defaultStorage
    val kind = personal.defaultKind ?: expiry?.kind
    val days = when {
        storage != InventoryStorage.Freezer && personal.learnedDays != null -> personal.learnedDays
        expiry == null || storage == null -> null
        storage == InventoryStorage.Freezer || !expiry.hasPrintedDate -> expiry.shelfLifeDays[storage]
        else -> expiry.typicalRemainingDays?.takeIf {
            storage == InventoryStorage.Room && kind == ExpiryKind.BestBefore && it >= inventoryData.longLifePantryDays
        }
    } ?: return ExpiryDraft(kind = kind, storage = categoryStorage)

    return ExpiryDraft(addDays(acquiredOn, days), kind ?: ExpiryKind.None, categoryStorage, isEstimated = true)
}
