package app.recipion.shared.inventory

import app.recipion.shared.config.InventoryListData
import app.recipion.shared.config.inventoryListData
import app.recipion.shared.ingredient.findIngredientCatalogEntry
import app.recipion.shared.ingredient.normalizeIngredientName
import app.recipion.shared.ingredient.toHiragana
import app.recipion.shared.itemcategory.itemCategories
import app.recipion.shared.text.compareJapanese
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// 在庫の一覧の「まとめ方」。
@Serializable
enum class InventoryGroupBy {
    @SerialName("zone")
    Zone,

    @SerialName("expiry")
    Expiry,

    @SerialName("added")
    Added,

    @SerialName("kana")
    Kana,

    @SerialName("category")
    Category,
}

// まとめ方と、その名前（選ぶ順）。
val inventoryGroupByOptions: List<Pair<InventoryGroupBy, String>>
    get() = inventoryListData.groupByOptions.map { it.value to it.label }

data class InventorySection(val label: String, val tiles: List<InventoryTile>)

data class InventoryArrangement(
    // 「早めに使う」に出すもの。
    val useSoon: List<InventoryTile> = emptyList(),
    val sections: List<InventorySection> = emptyList(),
)

/**
 * 在庫の一覧を、検索の言葉で絞り、まとめ方ごとの見出しに分ける（空の見出しは出さない）。
 * Web の arrange-inventory.ts・inventory-grouping.ts と同じ決まり（共通のデータ inventory-list.json で確かめる）。
 */
internal fun arrangeInventory(
    items: List<InventoryItem>,
    by: InventoryGroupBy,
    query: String,
    hideOutOfStock: Boolean,
    today: String,
    // 場所の中での、前に決めた並び（rankTiles）。ないものは、後ろに足す。
    ranks: Map<String, Int> = emptyMap(),
    // 量がなくなっても、かくさない食材（パネルを開いているもの）。
    keptItemId: String? = null,
): InventoryArrangement {
    val tiles = items.flatMap { it.toTiles(today) }
        .filter { !hideOutOfStock || !it.isOutOfStock || it.itemId == keptItemId }
        .sortedWith(byZone.thenBy { ranks[it.key] ?: Int.MAX_VALUE }.then(inZone))
    val matched = tiles.filter { it.matches(query) }
    val sorted = when (by) {
        InventoryGroupBy.Zone -> matched
        InventoryGroupBy.Kana -> matched.sortedWith(byReading)
        InventoryGroupBy.Added -> matched.sortedWith(byAdded)
        InventoryGroupBy.Expiry, InventoryGroupBy.Category -> matched.sortedWith(byExpiry)
    }
    val tilesByGroup = sorted.groupBy { groupIdOf(it, by, today) }

    return InventoryArrangement(
        // 期限でまとめているときと、探しているときは、出さない（同じものが、すぐ下に並ぶ）。
        useSoon = if (by == InventoryGroupBy.Expiry || query.isNotBlank()) emptyList() else pickUseSoon(tiles),
        sections = groupsOf(by).mapNotNull { (id, label) -> tilesByGroup[id]?.let { InventorySection(label, it) } },
    )
}

private val byZone: Comparator<InventoryTile>
    get() = inventoryListData.zones.map { it.id }.let { zones -> compareBy { zones.indexOf(it.zone) } }

// いまの並び。量を直しても行が動かないように、読み込んだときの並びを使い続ける。
internal fun rankTiles(items: List<InventoryItem>, today: String): Map<String, Int> =
    items.flatMap { it.toTiles(today) }.sortedWith(byZone.then(inZone)).withIndex().associate { (index, tile) -> tile.key to index }

private val byReading: Comparator<InventoryTile> =
    Comparator { a, b -> compareJapanese(toHiragana(a.reading), toHiragana(b.reading)) }

// 新しく入れた順（入れた日時のないものは最後）、同じなら読み仮名の順。
private val byAdded: Comparator<InventoryTile> =
    compareBy<InventoryTile, String?>(nullsLast(reverseOrder())) { it.addedAt }.then(byReading)

// 期限の近い・切れた食材を、近い順に（場所が分かれた食材は、1つにまとめる）。
private fun pickUseSoon(tiles: List<InventoryTile>): List<InventoryTile> =
    tiles.filter { it.expiry != null }
        .sortedBy { it.expiry?.daysLeft }
        .distinctBy { it.itemId }
        .take(inventoryListData.useSoonLimit)

private fun InventoryListData.DaysGroup.toPair() = id to label

private fun InventoryListData.Group.toPair() = id to label

// まとめ方ごとの、グループの ID と名前（出す順）。
private fun groupsOf(by: InventoryGroupBy): List<Pair<String, String>> = with(inventoryListData) {
    when (by) {
        InventoryGroupBy.Zone -> zones.map { it.id.name to it.label }
        InventoryGroupBy.Expiry -> expiryGroups.map { it.toPair() } + noExpiryGroup.toPair()
        InventoryGroupBy.Added -> addedGroups.map { it.toPair() } + notStockedGroup.toPair()
        InventoryGroupBy.Kana -> (kanaRows.map { it.label } + otherKana).map { it to it }
        InventoryGroupBy.Category -> itemCategories.map { it.id to it.label } + noCategoryGroup.toPair()
    }
}

private fun groupIdOf(tile: InventoryTile, by: InventoryGroupBy, today: String): String = with(inventoryListData) {
    when (by) {
        InventoryGroupBy.Zone -> tile.zone.name
        InventoryGroupBy.Expiry -> tile.expiresOn?.let { expiryGroups.idFor(daysBetween(today, it)) } ?: noExpiryGroup.id
        InventoryGroupBy.Added ->
            tile.addedAt?.let { addedGroups.idFor(daysBetween(japanDateOf(it), today)) } ?: notStockedGroup.id
        InventoryGroupBy.Kana ->
            toHiragana(tile.reading).firstOrNull()?.let { first -> kanaRows.find { first in it.characters }?.label } ?: otherKana
        InventoryGroupBy.Category -> tile.categoryId ?: noCategoryGroup.id
    }
}

private fun List<InventoryListData.DaysGroup>.idFor(days: Int): String =
    first { it.maxDays == null || days <= it.maxDays }.id

// 呼び名・食材名・読み仮名・カタログの別名で当てる（ひらがな・カタカナの違いは無視する）。
private fun InventoryTile.matches(query: String): Boolean {
    val text = normalizeIngredientName(query) ?: return true
    val entry = findIngredientCatalogEntry(ingredientName)

    return (listOf(name, ingredientName, reading) + entry?.aliases.orEmpty() + listOfNotNull(entry?.reading))
        .any { candidate -> normalizeIngredientName(candidate)?.contains(text) == true }
}
