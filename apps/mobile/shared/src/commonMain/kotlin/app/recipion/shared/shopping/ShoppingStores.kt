package app.recipion.shared.shopping

import app.recipion.shared.config.shoppingData
import app.recipion.shared.config.withMax
import app.recipion.shared.ingredient.normalizeIngredientName
import app.recipion.shared.text.foldText

fun isSameStoreName(left: String, right: String): Boolean = foldText(left) == foldText(right)

// 店を足せない（editingId を渡したら、その店の名前を変えられない）理由。できるなら null。
fun storeNameError(name: String, stores: List<ShoppingStore>, editingId: String? = null): String? {
    val rules = shoppingData.stores
    val messages = rules.errorMessages
    val trimmed = name.trim()

    return when {
        trimmed.isEmpty() -> messages.nameRequired
        trimmed.length > rules.maxNameLength -> messages.nameTooLong.withMax(rules.maxNameLength)
        editingId == null && stores.size >= rules.max -> messages.tooMany.withMax(rules.max)
        stores.any { it.id != editingId && isSameStoreName(it.name, name) } -> messages.duplicate
        else -> null
    }
}

// 店を、一覧の最後に足す。storeNameError() が null の名前だけに使う。
fun createShoppingStore(
    name: String,
    stores: List<ShoppingStore>,
    now: String = isoTimestampNow(),
    createId: () -> String = ::randomRecordId,
): ShoppingStore = ShoppingStore(createId(), name.trim(), stores.maxOfOrNull { it.sortOrder + 1 } ?: 0, now)

// 店を消す。その店の項目は「どこでも」に戻し、「いつも買う店」の記憶も消す。
fun removeStoreChange(memo: ShoppingMemoData, storeId: String): ShoppingMemoChange =
    ShoppingMemoChange(
        put = memo.items.filter { it.storeId == storeId }.map { it.copy(storeId = null) },
        delete = memo.stores.filter { it.id == storeId } + memo.storeDefaults.filter { it.storeId == storeId },
    )

// その食材を、いつも買う店（なければ null）。
fun ShoppingMemoData.defaultStoreId(itemName: String): String? {
    val nameKey = normalizeIngredientName(itemName) ?: return null

    return storeDefaults.find { it.nameKey == nameKey }?.storeId?.takeIf { id -> stores.any { it.id == id } }
}

// 項目の店を、その食材を「いつも買う店」として覚える（「どこでも」にしたら忘れる）。
internal fun rememberStoreChange(memo: ShoppingMemoData, item: ShoppingItem): ShoppingMemoChange {
    val nameKey = normalizeIngredientName(item.name) ?: return ShoppingMemoChange()
    val current = memo.storeDefaults.find { it.nameKey == nameKey }

    return when (item.storeId) {
        current?.storeId -> ShoppingMemoChange()
        null -> ShoppingMemoChange(delete = listOfNotNull(current))
        else -> ShoppingMemoChange(put = listOf(ShoppingStoreDefault(nameKey, item.storeId)))
    }
}

// store が null のまとまりは「どこでも」。
data class ShoppingStoreGroup(
    val store: ShoppingStore?,
    val items: List<ShoppingItem>,
    val branches: List<ShoppingBranchView> = emptyList(),
)

// 店ごとにまとめる（店の並び順。「どこでも」は最後。何もない店は出さない）。条件つきのメモは、条件の材料の店に入れる。
// 消した店の項目は「どこでも」に入れる。
// currentStoreId（今いる店）を渡すと、その店と「どこでも」のものだけにする。
fun groupShoppingByStore(
    items: List<ShoppingItem>,
    branches: List<ShoppingBranchView>,
    stores: List<ShoppingStore>,
    currentStoreId: String? = null,
): List<ShoppingStoreGroup> {
    val ids = stores.map { it.id }.toSet()

    fun isShown(storeId: String?) = currentStoreId == null || storeId == null || storeId == currentStoreId

    val itemsByStore = items.filter { isShown(it.storeId) }.groupBy { item -> item.storeId.takeIf { it in ids } }
    val branchesByStore = branches.filter { isShown(it.storeId) }.groupBy { branch -> branch.storeId.takeIf { it in ids } }

    return (stores.sortedBy { it.sortOrder } + null)
        .map { ShoppingStoreGroup(it, itemsByStore[it?.id].orEmpty(), branchesByStore[it?.id].orEmpty()) }
        .filter { it.items.isNotEmpty() || it.branches.isNotEmpty() }
}
