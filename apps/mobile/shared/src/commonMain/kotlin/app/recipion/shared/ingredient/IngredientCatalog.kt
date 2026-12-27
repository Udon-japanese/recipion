package app.recipion.shared.ingredient

import app.recipion.shared.config.INGREDIENT_CATALOG_JSON
import app.recipion.shared.shopping.InventoryConversion
import app.recipion.shared.shopping.InventoryTrackingMode
import app.recipion.shared.shopping.StockUnitCode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// 食材のカタログ（shared-data/generated/ingredient-catalog.json。正本は Web の TS）。使う欄だけ読む。
@Serializable
data class IngredientCatalogEntry(
    val id: String,
    val name: String,
    val aliases: List<String>,
    val stockUnitCode: StockUnitCode,
    val defaultTrackingMode: InventoryTrackingMode,
    val density: Density? = null,
    val categoryId: String? = null,
    val presets: List<PurchasePreset> = emptyList(),
    val unitWeights: List<UnitWeight> = emptyList(),
    val usualRetailUnit: UsualRetailUnit? = null,
) {
    @Serializable
    data class PurchasePreset(
        val label: String,
        val quantity: Double,
        val unitLabel: String,
        val inventoryConversion: InventoryConversion,
    )

    @Serializable
    data class Density(val gramsPerMl: Double)

    @Serializable
    data class UnitWeight(val unit: String, val grams: Double, val size: String? = null)

    @Serializable
    data class UsualRetailUnit(val unitLabel: String)
}

internal val catalogJson = Json { ignoreUnknownKeys = true }

private val entriesByName: Map<String, IngredientCatalogEntry> by lazy {
    buildMap {
        for (entry in catalogJson.decodeFromString<List<IngredientCatalogEntry>>(INGREDIENT_CATALOG_JSON)) {
            // 別名が重複したときは、先に書いた食材を優先する。
            (entry.aliases + entry.name).mapNotNull(::normalizeIngredientName).forEach { if (it !in this) put(it, entry) }
        }
    }
}

fun findIngredientCatalogEntry(name: String): IngredientCatalogEntry? =
    normalizeIngredientName(name)?.let { entriesByName[it] }
