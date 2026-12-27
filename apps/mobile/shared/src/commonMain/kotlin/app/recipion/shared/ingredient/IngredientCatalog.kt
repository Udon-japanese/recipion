package app.recipion.shared.ingredient

import app.recipion.shared.config.INGREDIENT_CATALOG_JSON
import app.recipion.shared.inventory.ExpiryKind
import app.recipion.shared.inventory.InventoryStorage
import app.recipion.shared.shopping.InventoryConversion
import app.recipion.shared.shopping.InventoryTrackingMode
import app.recipion.shared.shopping.StockUnitCode
import app.recipion.shared.text.normalizeNfkc
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// 食材のカタログ（shared-data/generated/ingredient-catalog.json。正本は Web の TS）。使う欄だけ読む。
@Serializable
data class IngredientCatalogEntry(
    val id: String,
    val name: String,
    val aliases: List<String>,
    val reading: String? = null,
    val stockUnitCode: StockUnitCode,
    val defaultTrackingMode: InventoryTrackingMode,
    val density: Density? = null,
    val categoryId: String? = null,
    val presets: List<PurchasePreset> = emptyList(),
    val unitWeights: List<UnitWeight> = emptyList(),
    val usualRetailUnit: UsualRetailUnit? = null,
    val expiry: IngredientExpiry? = null,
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
    data class UsualRetailUnit(val unitLabel: String, val quantity: Double, val approximate: Boolean = false)
}

// 期限の目安の元になるデータ。
@Serializable
data class IngredientExpiry(
    val kind: ExpiryKind? = null,
    val defaultStorage: InventoryStorage? = null,
    val hasPrintedDate: Boolean,
    val typicalRemainingDays: Int? = null,
    val shelfLifeDays: Map<InventoryStorage, Int> = emptyMap(),
)

internal val catalogJson = Json { ignoreUnknownKeys = true }

private val catalogEntries: List<IngredientCatalogEntry> by lazy { catalogJson.decodeFromString(INGREDIENT_CATALOG_JSON) }

private val entriesByName: Map<String, IngredientCatalogEntry> by lazy {
    buildMap {
        for (entry in catalogEntries) {
            // 別名が重複したときは、先に書いた食材を優先する。
            (entry.aliases + entry.name).mapNotNull(::normalizeIngredientName).forEach { if (it !in this) put(it, entry) }
        }
    }
}

fun findIngredientCatalogEntry(name: String): IngredientCatalogEntry? =
    normalizeIngredientName(name)?.let { entriesByName[it] }

// 名前の終わりの、括弧つきの説明（「鶏もも肉(大きめ)」の「(大きめ)」）。
private val trailingNote = Regex("^(.+?) *\\([^()]*\\)$")

// 同じ食材か。カタログにない名前は、終わりの括弧つきの説明を除くとカタログにあれば、その食材とみなす。
internal fun isSameIngredient(a: String, b: String): Boolean = matchingKey(a) == matchingKey(b)

private fun matchingKey(name: String): String =
    (findIngredientCatalogEntry(name) ?: trailingNote.find(normalizeNfkc(name))?.let { findIngredientCatalogEntry(it.groupValues[1]) })?.id
        ?: normalizeIngredientName(name).orEmpty()

// 食材ごとに覚えるときのキー。同じ食材の別名（「しょうゆ」「醤油」）は、同じキー。
internal fun ingredientMemoryKey(name: String): String =
    findIngredientCatalogEntry(name)?.id ?: normalizeIngredientName(name).orEmpty()

// 検索の対象：名前・別名・読み仮名。
private val searchIndex: List<Pair<IngredientCatalogEntry, List<String>>> by lazy {
    catalogEntries.map { entry ->
        entry to (listOf(entry.name) + entry.aliases + listOfNotNull(entry.reading)).map(::foldIngredientSearchText)
    }
}

// 入力に合う食材を、近い順（完全一致 → 前方一致 → 部分一致。同じ近さは、カタログの順）に返す。Web の searchIngredientCatalog と同じ決まり。
fun searchIngredientCatalog(query: String, limit: Int): List<IngredientCatalogEntry> {
    val folded = foldIngredientSearchText(query).ifEmpty { return emptyList() }

    return searchIndex
        .mapNotNull { (entry, names) ->
            when {
                folded in names -> entry to 0
                names.any { it.startsWith(folded) } -> entry to 1
                names.any { folded in it } -> entry to 2
                else -> null
            }
        }
        .sortedBy { (_, rank) -> rank }
        .take(limit)
        .map { (entry, _) -> entry }
}

// 名前の欄に出す候補。カタログの名前になったら、決まったとみなして出さない。
// ただし、変換中（isComposing）は出す（「たまご」を変換し終える前に、「卵」を選べるように）。
fun suggestIngredientNames(text: String, isComposing: Boolean, limit: Int = 8): List<String> =
    if (!isComposing && findIngredientCatalogEntry(text) != null) {
        emptyList()
    } else {
        searchIngredientCatalog(text, limit).map { it.name }
    }
