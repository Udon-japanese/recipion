package app.recipion.shared.shopping

import app.recipion.shared.itemcategory.inferItemCategory
import app.recipion.shared.itemcategory.itemCategories
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@OptIn(ExperimentalTime::class)
internal fun nowMillis(): Double = Clock.System.now().toEpochMilliseconds().toDouble()

// Web の Date#toISOString と同じく、ミリ秒までの UTC の時刻。
@OptIn(ExperimentalTime::class)
fun isoTimestampNow(): String = Instant.fromEpochMilliseconds(Clock.System.now().toEpochMilliseconds()).toString()

@OptIn(ExperimentalUuidApi::class)
fun randomRecordId(): String = Uuid.random().toString()

// 一覧に出す項目（購入済みと、条件つきメモの中の項目は出さない）。
fun visibleShoppingItems(items: List<ShoppingItem>): List<ShoppingItem> =
    items.filter { it.status != ShoppingItemStatus.Purchased && it.branchId == null }.sortedBy { it.sortOrder }

// 購入済みの項目。一覧とは別に、まとめて出す。
fun purchasedShoppingItems(items: List<ShoppingItem>): List<ShoppingItem> =
    items.filter { it.status == ShoppingItemStatus.Purchased }.sortedBy { it.sortOrder }

// 確かめたときの状態（チェック済み・購入済み）のままの項目だけを消す。確かめている間に、ほかの端末で変わったものは残す。
internal fun removeItemsChange(memo: ShoppingMemoData, confirmed: List<ShoppingItem>): ShoppingMemoChange {
    val statuses = confirmed.associate { it.id to it.status }

    return ShoppingMemoChange(delete = memo.items.filter { statuses[it.id] == it.status })
}

// 入力から、一覧の最後に足す項目を作る。errorMessage() が null の入力だけに使う。
fun createShoppingItem(
    draft: ShoppingItemDraft,
    memo: ShoppingMemoData,
    now: String = isoTimestampNow(),
    createId: () -> String = ::randomRecordId,
): ShoppingItem {
    val empty = ShoppingItem(
        id = createId(),
        name = "",
        quantity = 1.0,
        unitLabel = null,
        inventoryConversion = null,
        categoryId = null,
        categoryAssignment = null,
        storeId = null,
        branchId = null,
        branchSide = null,
        status = ShoppingItemStatus.Pending,
        sortOrder = memo.items.maxOfOrNull { it.sortOrder + 1 } ?: 0.0,
        createdAt = now,
        updatedAt = now,
    )

    return draft.applyTo(empty, now)
}

fun toggleShoppingItem(item: ShoppingItem, now: String = isoTimestampNow()): ShoppingItem =
    when (item.status) {
        ShoppingItemStatus.Purchased -> item
        ShoppingItemStatus.Pending -> item.copy(status = ShoppingItemStatus.Checked, updatedAt = now)
        ShoppingItemStatus.Checked -> item.copy(status = ShoppingItemStatus.Pending, updatedAt = now)
    }

// カテゴリを決めていない項目を、名前からの推定で埋める（自分で「なし」にしたものは、変えない）。変えた項目だけを返す。
fun categorizeUnassignedItems(items: List<ShoppingItem>, now: String = isoTimestampNow()): List<ShoppingItem> =
    items.filter { it.categoryAssignment == null }.mapNotNull { item ->
        if (item.categoryId != null) {
            item.copy(categoryAssignment = CategoryAssignment.Manual, updatedAt = now)
        } else {
            inferItemCategory(item.name)?.let {
                item.copy(categoryId = it, categoryAssignment = CategoryAssignment.Automatic, updatedAt = now)
            }
        }
    }

// 売り場順（reversed は逆回り）に並べ直す。同じカテゴリの中は、今の順番のまま。順番の変わった項目だけを返す。
fun sortItemsByCategory(items: List<ShoppingItem>, reversed: Boolean, now: String = isoTimestampNow()): List<ShoppingItem> {
    val ranks = itemCategories.withIndex().associate { (index, category) -> category.id to index }
    val sorted = items.sortedWith(compareBy({ ranks[it.categoryId] ?: ranks.size }, { it.sortOrder }))

    return (if (reversed) sorted.reversed() else sorted).mapIndexedNotNull { index, item ->
        if (item.sortOrder == index.toDouble()) null else item.copy(sortOrder = index.toDouble(), updatedAt = now)
    }
}
