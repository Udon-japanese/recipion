package app.recipion.shared.inventory

import androidx.room.Room
import app.recipion.shared.api.ApiException
import app.recipion.shared.localdb.LocalDatabase
import app.recipion.shared.localdb.buildLocalDatabase
import app.recipion.shared.shopping.BranchSide
import app.recipion.shared.shopping.ConfirmPurchaseResult
import app.recipion.shared.shopping.OwnerScope
import app.recipion.shared.shopping.ShoppingItem
import app.recipion.shared.shopping.ShoppingItemStatus
import app.recipion.shared.shopping.ShoppingMemoStore
import kotlinx.coroutines.test.runTest
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

private const val T = "2026-12-27T00:00:00.000Z"
private val user = OwnerScope.User("u1")

private fun item(name: String, unitLabel: String? = "g", categoryId: String? = null, status: ShoppingItemStatus = ShoppingItemStatus.Checked) =
    ShoppingItem(name, name, 1.0, unitLabel, null, categoryId, null, null, null, null, status, 0.0, T, T)

class InventoryPurchaseSyncerTest {
    private val database: LocalDatabase = buildLocalDatabase(Room.inMemoryDatabaseBuilder<LocalDatabase>())
    private val store = ShoppingMemoStore(database)
    private val sent = mutableListOf<String>()
    private val failures = mutableMapOf<String, Exception>()
    private val syncer = InventoryPurchaseSyncer(database) { _, purchase ->
        failures[purchase.ingredientName]?.let { throw it }
        sent += purchase.ingredientName
    }

    @AfterTest
    fun close() = database.close()

    private suspend fun statuses(owner: OwnerScope = user) = store.read(owner).items.associate { it.id to it.status }

    // 購入済みにするのは、チェックしたものだけ。在庫へ送るのは、日用品のほか。条件つきのメモの中は、触らない。
    @Test
    fun confirmMarksItemsAndQueuesPurchases() = runTest {
        store.put(
            user,
            listOf(
                item("肉"),
                item("洗剤", unitLabel = null, categoryId = "household"),
                item("未チェック", status = ShoppingItemStatus.Pending),
                item("条件の中").copy(branchId = "b", branchSide = BranchSide.Then),
            ),
        )

        assertEquals(ConfirmPurchaseResult.Confirmed, store.confirmPurchase(user))
        assertEquals(
            mapOf(
                "肉" to ShoppingItemStatus.Purchased,
                "洗剤" to ShoppingItemStatus.Purchased,
                "未チェック" to ShoppingItemStatus.Pending,
                "条件の中" to ShoppingItemStatus.Checked,
            ),
            statuses(),
        )
        assertEquals(PurchaseSyncResult(syncedCount = 1), syncer.sync(user))
        assertEquals(listOf("肉"), sent)
        assertEquals(0, syncer.countPending(user))
    }

    // 換算の決まらないものがあれば、何も書かない。
    @Test
    fun missingConversionWritesNothing() = runTest {
        store.put(user, listOf(item("肉"), item("謎の食材", unitLabel = "袋")))

        val result = assertIs<ConfirmPurchaseResult.MissingConversion>(store.confirmPurchase(user))

        assertEquals(listOf("謎の食材"), result.items.map { it.name })
        assertEquals(setOf(ShoppingItemStatus.Checked), statuses().values.toSet())
        assertEquals(0, syncer.countPending(user))
    }

    // 断られたもの・サーバーの失敗は残りを止めず、届かないとき・ログインの問題は止める。送れなかったものは、端末に残る。
    @Test
    fun failuresKeepPurchases() = runTest {
        data class Case(val error: Exception, val sent: List<String>, val rejectedCount: Int, val hasProblem: Boolean)

        store.put(user, listOf(item("a"), item("b"), item("c")))
        store.confirmPurchase(user)
        val order = database.inventoryPurchases().purchases(user.key).map { it.payload }

        listOf(
            Case(IOException(), emptyList(), 0, true),
            Case(ApiException("ACCOUNT_CHANGED", 403, "違う人"), emptyList(), 0, true),
            Case(ApiException("INVALID_INPUT", 400, "換算できません"), listOf("b", "c"), 1, false),
            Case(ApiException("INTERNAL", 500, "失敗"), emptyList(), 0, true),
        ).forEach { case ->
            sent.clear()
            failures["a"] = case.error

            val result = syncer.sync(user)

            assertEquals(case.sent, sent, "$case")
            assertEquals(case.rejectedCount, result.rejected.size, "$case")
            assertEquals(case.hasProblem, result.problem != null, "$case")
        }
        assertEquals(order.take(1), database.inventoryPurchases().purchases(user.key).map { it.payload })

        failures.clear()
        assertEquals(PurchaseSyncResult(syncedCount = 1), syncer.sync(user))
    }

    // ゲストの購入は送らずに残し、ログインして移すと、その人の購入として送る。
    @Test
    fun guestPurchasesMoveToUser() = runTest {
        store.put(OwnerScope.Guest, listOf(item("肉")))
        store.confirmPurchase(OwnerScope.Guest)

        assertEquals(PurchaseSyncResult(), syncer.sync(user))

        store.adoptGuest(user)

        assertEquals(0, syncer.countPending(OwnerScope.Guest))
        assertEquals(PurchaseSyncResult(syncedCount = 1), syncer.sync(user))
    }
}
