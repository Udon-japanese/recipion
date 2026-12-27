package app.recipion.shared.shopping

import app.recipion.shared.config.SHOPPING_STORE_CASES_JSON
import app.recipion.shared.config.shoppingData
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@Serializable
private data class SameNameCase(val left: String, val right: String, val expected: Boolean)

@Serializable
private data class StoreItem(val name: String, val store: String?)

@Serializable
private data class Group(val store: String?, val items: List<String>, val branches: List<String>)

@Serializable
private data class GroupCase(
    val title: String,
    val stores: List<String>,
    val currentStore: String?,
    val items: List<StoreItem>,
    val branches: List<StoreItem>,
    val expected: List<Group>,
)

@Serializable
private data class StoreCases(val sameName: List<SameNameCase>, val groupByStore: List<GroupCase>)

private const val T = "2026-12-27T00:00:00.000Z"

private fun store(name: String, sortOrder: Int = 0) = ShoppingStore(name, name, sortOrder, T)

private fun create(draft: ShoppingItemDraft) =
    createShoppingItem(draft, ShoppingMemoData(), now = T, createId = { "id-${draft.name}" })

private fun branchIn(title: String, storeId: String?) = ShoppingBranchView(
    ShoppingBranch(title, "売っていたら", null, null, 0, T),
    title,
    conditionItem = create(ShoppingItemDraft("材料", storeId = storeId)),
    thenItems = emptyList(),
    elseItems = emptyList(),
)

class ShoppingStoresTest {
    private val cases = Json.decodeFromString<StoreCases>(SHOPPING_STORE_CASES_JSON)

    @Test
    fun namesAndGroupsMatchWeb() {
        for (case in cases.sameName) assertEquals(case.expected, isSameStoreName(case.left, case.right), "$case")

        for (case in cases.groupByStore) {
            val groups = groupShoppingByStore(
                case.items.map { create(ShoppingItemDraft(it.name, storeId = it.store)) },
                case.branches.map { branchIn(it.name, it.store) },
                // 店の順番は、渡す順ではなく sortOrder で決まる。
                case.stores.mapIndexed { index, name -> store(name, index) }.reversed(),
                case.currentStore,
            )

            assertEquals(case.expected, groups.map { Group(it.store?.name, it.items.map(ShoppingItem::name), it.branches.map { view -> view.title }) }, case.title)
        }
    }

    @Test
    fun storeNameErrors() {
        val limits = shoppingData.stores
        val full = List(limits.max) { store("店$it", it) }

        assertNull(storeNameError("あ".repeat(limits.maxNameLength), emptyList()))
        assertNotNull(storeNameError(" ", emptyList()))
        assertNotNull(storeNameError("あ".repeat(limits.maxNameLength + 1), emptyList()))
        assertNotNull(storeNameError("店0", listOf(store("店0"))))
        assertEquals("店は20件までです", storeNameError("新しい店", full))
        // 名前の変更は、上限に達していてもできて、自分とは比べない。
        assertNull(storeNameError("店0", full, editingId = "店0"))
        assertNotNull(storeNameError("店1", full, editingId = "店0"))
    }

    // 店を消したら、項目を「どこでも」に戻し、記憶も消す。ほかの店のものは変えない。
    @Test
    fun removingStoreClearsReferences() {
        val milk = create(ShoppingItemDraft("牛乳", storeId = "A"))
        val egg = create(ShoppingItemDraft("卵", storeId = "B"))
        val memo = ShoppingMemoData(
            items = listOf(milk, egg),
            stores = listOf(store("A"), store("B", 1)),
            storeDefaults = listOf(ShoppingStoreDefault("牛乳", "A"), ShoppingStoreDefault("卵", "B")),
        )

        assertEquals(
            ShoppingMemoChange(put = listOf(milk.copy(storeId = null)), delete = listOf(store("A"), ShoppingStoreDefault("牛乳", "A"))),
            removeStoreChange(memo, "A"),
        )
    }

    // 店は「自分で選んだ店 → いつも買う店 → 前回の店」の順で決まる。
    @Test
    fun draftStorePriority() {
        val memo = ShoppingMemoData(stores = listOf(store("A"), store("B", 1)), storeDefaults = listOf(ShoppingStoreDefault("卵", "B")))
        val next = ShoppingItemDraft("牛乳").withStore("A").next()

        assertEquals("A", next.rename("パン", memo).storeId)
        assertEquals("B", next.rename("卵", memo).storeId)
        assertEquals("A", next.rename("卵", memo).rename("パン", memo).storeId)
        assertNull(next.withStore(null).rename("卵", memo).storeId)
    }

    // 店が変わったときだけ覚え、「どこでも」にしたら忘れる（変わらなければ、送る印を付けない）。
    @Test
    fun rememberingStoreWritesOnlyChanges() {
        val saved = ShoppingStoreDefault("卵", "A")
        val memo = ShoppingMemoData(storeDefaults = listOf(saved))

        assertEquals(ShoppingMemoChange(), rememberStoreChange(memo, create(ShoppingItemDraft("卵", storeId = "A"))))
        assertEquals(ShoppingMemoChange(put = listOf(ShoppingStoreDefault("卵", "B"))), rememberStoreChange(memo, create(ShoppingItemDraft("卵", storeId = "B"))))
        assertEquals(ShoppingMemoChange(delete = listOf(saved)), rememberStoreChange(memo, create(ShoppingItemDraft("卵"))))
        assertEquals(ShoppingMemoChange(), rememberStoreChange(memo, create(ShoppingItemDraft("牛乳"))))
    }
}
