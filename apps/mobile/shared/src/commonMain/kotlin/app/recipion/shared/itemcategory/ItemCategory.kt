package app.recipion.shared.itemcategory

import app.recipion.shared.config.ITEM_CATEGORY_JSON
import app.recipion.shared.ingredient.catalogJson
import app.recipion.shared.ingredient.findIngredientCatalogEntry
import app.recipion.shared.ingredient.normalizeIngredientName
import app.recipion.shared.inventory.InventoryStorage
import kotlinx.serialization.Serializable

@Serializable
data class ItemCategory(
    val id: String,
    val label: String,
    // カテゴリから決まる、在庫の保存方法（冷凍食品は冷凍、など）。
    val storage: InventoryStorage? = null,
)

@Serializable
private data class ItemCategoryData(val categories: List<ItemCategory>, val householdItemNames: List<String>)

private val data: ItemCategoryData by lazy { catalogJson.decodeFromString(ITEM_CATEGORY_JSON) }

private val householdNames: Set<String> by lazy { data.householdItemNames.mapNotNull(::normalizeIngredientName).toSet() }

// 並びは、標準の売り場順。
val itemCategories: List<ItemCategory> get() = data.categories

// 名前からカテゴリを推定する。食材はカタログ、日用品は名前の一覧（どちらも完全一致）。
fun inferItemCategory(name: String): String? =
    findIngredientCatalogEntry(name)?.categoryId
        ?: "household".takeIf { normalizeIngredientName(name) in householdNames }

// カタログを読み込んでおく（最初の1回は JSON を読むので、画面のスレッドの外で呼ぶ）。
internal fun preloadItemCategories() {
    itemCategories.forEach { inferItemCategory(it.label) }
}
