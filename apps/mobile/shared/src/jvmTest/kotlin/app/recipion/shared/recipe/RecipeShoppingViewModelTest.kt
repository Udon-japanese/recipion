package app.recipion.shared.recipe

import androidx.room.Room
import app.recipion.shared.inventory.InventoryAdjustment
import app.recipion.shared.inventory.InventoryItemChange
import app.recipion.shared.inventory.InventoryRegistration
import app.recipion.shared.inventory.InventoryRemote
import app.recipion.shared.inventory.InventoryRepository
import app.recipion.shared.localdb.LocalDatabase
import app.recipion.shared.localdb.buildLocalDatabase
import app.recipion.shared.shopping.OwnerScope
import app.recipion.shared.shopping.ShoppingMemoStore
import app.recipion.shared.shopping.ShoppingPushRecord
import app.recipion.shared.shopping.ShoppingPushResult
import app.recipion.shared.shopping.ShoppingSyncPage
import app.recipion.shared.shopping.ShoppingSyncRemote
import app.recipion.shared.shopping.ShoppingSyncer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val user = OwnerScope.User("u1")

private fun choice(amountMode: String, quantity: Int) =
    """{"amountMode":"$amountMode","duplicateMode":"max","action":"add","memoItemId":null,"quantity":$quantity,"unitLabel":null,"isRecommended":true,"notes":[]}"""

private val PLAN_JSON =
    """{"notices":[],"problem":null,"rows":[{"id":"n","name":"塩","amountText":null,"sectionTitle":null,"isOutOfStock":true,"notes":[],""" +
        """"choices":[${choice("usual", 1)},${choice("recipe", 2)}]}]}"""

@OptIn(ExperimentalCoroutinesApi::class)
class RecipeShoppingViewModelTest {
    private val database: LocalDatabase = buildLocalDatabase(Room.inMemoryDatabaseBuilder<LocalDatabase>())
    private val store = ShoppingMemoStore(database)
    private val requests = mutableListOf<RecipeShoppingRequest>()
    private val registered = mutableListOf<InventoryRegistration>()
    private val unmanaged = mutableListOf<String>()
    private var respondPlan: () -> String = { PLAN_JSON }

    private val recipes = RecipeRepository(
        database,
        object : RecipeRemote {
            override suspend fun fetchList(ownerScope: OwnerScope.User) = error("使わない")

            override suspend fun fetchHouseholdSize(ownerScope: OwnerScope.User) = error("使わない")

            override suspend fun fetchView(ownerScope: OwnerScope.User, publicId: String) = error("使わない")

            override suspend fun fetchLinked(ownerScope: OwnerScope.User, publicIds: List<String>) = error("使わない")

            override suspend fun planShopping(ownerScope: OwnerScope.User, request: RecipeShoppingRequest): String {
                requests += request
                return respondPlan()
            }

            override suspend fun markUnmanaged(ownerScope: OwnerScope.User, ingredientName: String) {
                unmanaged += ingredientName
            }
        },
    )

    private val inventory = InventoryRepository(
        database,
        object : InventoryRemote {
            override suspend fun fetch(ownerScope: OwnerScope.User) = error("使わない")

            override suspend fun adjust(adjustment: InventoryAdjustment) = error("使わない")

            override suspend fun change(change: InventoryItemChange) = error("使わない")

            override suspend fun delete(inventoryItemId: String) = error("使わない")

            override suspend fun register(ownerScope: OwnerScope.User, registration: InventoryRegistration) {
                registered += registration
            }
        },
    )

    // 同期は、いつも失敗させる（送れなくても、メモには入る）。
    private val syncer = ShoppingSyncer(
        store,
        object : ShoppingSyncRemote {
            override suspend fun push(ownerScope: OwnerScope.User, records: List<ShoppingPushRecord>): List<ShoppingPushResult> = throw IOException()

            override suspend fun pull(ownerScope: OwnerScope.User, after: Long): ShoppingSyncPage = throw IOException()
        },
    )

    @AfterTest
    fun close() = database.close()

    private suspend fun RecipeShoppingViewModel.settled() = state.first { !it.isLoading && it.busyId == null && (it.plan != null || it.errorMessage != null) }

    private suspend fun open(): RecipeShoppingViewModel = RecipeShoppingViewModel(user, "r1", recipes, inventory, syncer).also {
        it.open(wantedYield = 4.0)
        it.settled()
    }

    private fun runWithMain(test: suspend () -> Unit) = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            test()
        } finally {
            Dispatchers.resetMain()
        }
    }

    // 入れたら、メモを読み直した計画に替え、選び方を変えるまで、もう一度は入れられない。量の決め方は、次も同じ。
    @Test
    fun appliesOnce() = runWithMain {
        val viewModel = open()

        viewModel.chooseAmountMode(AmountMode.RECIPE)
        viewModel.apply()
        viewModel.state.first { it.appliedCount != null && !it.isLoading }
        viewModel.apply()

        assertEquals(listOf("塩" to 2.0), store.read(user).items.map { it.name to it.quantity })
        assertEquals(listOf(emptyList(), listOf("塩")), requests.map { request -> request.memoItems.map { it.name } })
        assertFalse(viewModel.state.value.canApply)
        viewModel.chooseDuplicateMode(DuplicateMode.MAX)
        assertTrue(viewModel.state.value.canApply)
        assertEquals(AmountMode.RECIPE, open().state.value.amountMode)
    }

    // 入れたあとに読み直せなければ、古い計画で二重に入れないよう、計画を捨てる。
    @Test
    fun dropsStalePlan() = runWithMain {
        val viewModel = open()

        respondPlan = { throw IOException() }
        viewModel.apply()
        viewModel.state.first { it.errorMessage != null }

        assertNull(viewModel.state.value.plan)
        assertEquals(1, store.read(user).items.size)

        respondPlan = { PLAN_JSON }
        viewModel.reload()
        assertNotNull(viewModel.settled().plan)
    }

    // 「ある」「管理しない」は、サーバーに書いてから、比べ直す。
    @Test
    fun changesStockThenReplans() = runWithMain {
        val viewModel = open()
        val row = viewModel.state.value.rows.single()

        viewModel.registerAvailable(row)
        viewModel.state.first { requests.size == 2 && it.busyId == null }
        viewModel.markUnmanaged(row)
        viewModel.state.first { requests.size == 3 && it.busyId == null }

        assertEquals(listOf(Triple("塩", 0.0, true)), registered.map { Triple(it.ingredientName, it.initialQuantity, it.markAsAvailable) })
        assertEquals(listOf("塩"), unmanaged)
    }
}
