package app.recipion.shared.recipe

import androidx.room.Room
import app.recipion.shared.inventory.ConsumptionCorrection
import app.recipion.shared.inventory.ConsumptionUndo
import app.recipion.shared.inventory.InventoryAdjustment
import app.recipion.shared.inventory.InventoryRepository
import app.recipion.shared.inventory.MadeRecipeStocking
import app.recipion.shared.inventory.UnusedInventoryRemote
import app.recipion.shared.localdb.LocalDatabase
import app.recipion.shared.localdb.buildLocalDatabase
import app.recipion.shared.shopping.OwnerScope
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
private const val T = "2026-12-27T00:00:00.000Z"

private fun stock(id: String, quantity: Int) =
    """{"inventoryItemId":"$id","ingredientId":"g-$id","name":"$id","displayName":null,"art":null,"categoryId":null,"quantity":$quantity,
        "lots":[{"id":"l-$id","quantity":$quantity,"acquiredOn":"2026-12-27","storage":null,"expiresOn":null,"expiryKind":null,
        "expirySource":null,"purchaseUnit":{"label":"個","quantity":100,"quantityUnitLabel":"g"},"createdAt":"$T"}],
        "stockUnitCode":"count","stockUnitLabel":"個","trackingMode":"exact","defaultExpiryKind":null,"defaultStorage":null,"updatedAt":"$T"}"""

private fun deduction(itemId: String, quantity: Int) =
    """{"inventoryItemId":"$itemId","stockUnitCode":"count","stockUnitLabel":"個","quantity":$quantity,"amountText":"${quantity}個","note":null}"""

private val PLAN_JSON = """{"problem":null,"yieldText":"2人分","batches":1,
    "rows":[{"id":"n1","name":"卵","deduction":${deduction("egg", 2)}},{"id":"n2","name":"玉ねぎ","deduction":${deduction("onion", 1)}}],
    "choices":[{"id":"n3","name":"ねぎ","text":"まだ引いていません","options":[{"label":"冷凍ねぎを引く","deduction":${deduction("frozen", 1)}}]}],
    "skipped":[],"stockItems":[${stock("egg", 4)},${stock("onion", 3)},${stock("frozen", 2)}]}"""

@OptIn(ExperimentalCoroutinesApi::class)
class RecipeCookViewModelTest {
    private val database: LocalDatabase = buildLocalDatabase(Room.inMemoryDatabaseBuilder<LocalDatabase>())
    private val adjustments = mutableListOf<InventoryAdjustment>()
    private val corrections = mutableListOf<ConsumptionCorrection>()
    private val undos = mutableListOf<ConsumptionUndo>()
    private val stockings = mutableListOf<MadeRecipeStocking>()
    private val records = mutableListOf<RecipeCookRecord>()
    private val canceled = mutableListOf<String>()

    // ここにある食材は、引けない。
    private val unreachable = mutableSetOf<String>()
    private var canStock = true

    private val recipes = RecipeRepository(
        database,
        object : UnusedRecipeRemote() {
            override suspend fun planCook(ownerScope: OwnerScope.User, request: RecipeCookRequest) = PLAN_JSON

            override suspend fun recordCook(record: RecipeCookRecord): String {
                records += record
                return """{"count":1,"lastCookedAt":"$T"}"""
            }

            override suspend fun cancelCook(recipePublicId: String, sourceId: String): String {
                canceled += sourceId
                return """{"count":0,"lastCookedAt":null}"""
            }
        },
    )

    private val inventory = InventoryRepository(
        database,
        object : UnusedInventoryRemote() {
            override suspend fun adjust(adjustment: InventoryAdjustment): String {
                adjustments += adjustment
                if (adjustment.inventoryItemId in unreachable) throw IOException()
                return """{"status":"applied","transactionId":"${adjustment.transactionId}","quantity":0,"lots":[]}"""
            }

            override suspend fun correctConsumption(correction: ConsumptionCorrection): String {
                corrections += correction
                return """{"status":"applied","consumedQuantity":${correction.quantity},"quantity":0,"lots":[]}"""
            }

            override suspend fun undoConsumption(undo: ConsumptionUndo): String {
                undos += undo
                return """{"status":"undone","items":[],"unreturnedProduction":0.5}"""
            }

            override suspend fun stockMadeRecipe(stocking: MadeRecipeStocking) {
                stockings += stocking
                if (!canStock) throw IOException()
            }
        },
    )

    @AfterTest
    fun close() = database.close()

    private var nextId = 0
    private val viewModel = RecipeCookViewModel(user, "r1", recipes, inventory, createId = { "id${nextId++}" })

    private val outcome get() = assertNotNull(viewModel.state.value.outcome)

    private suspend fun settled() = viewModel.state.first { !it.isWorking }

    private suspend fun cook(putsInStock: Boolean = false) {
        viewModel.cook(wantedYield = null, putsInStock = putsInStock)
        settled()
    }

    private fun runWithMain(test: suspend () -> Unit) = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            test()
        } finally {
            Dispatchers.resetMain()
        }
    }

    // 失敗しても残りは続け、やり直すと、済んでいないものだけを同じ ID で送る（二重に引かない）。
    @Test
    fun retriesOnlyUnfinished() = runWithMain {
        unreachable += "egg"
        canStock = false
        cook(putsInStock = true)

        assertEquals(listOf("卵"), outcome.failed.map { it.name })
        assertEquals("引けなかった分をやり直す", outcome.retryLabel)
        assertEquals(1, outcome.deductedCount)
        assertEquals(1, records.size)

        unreachable.clear()
        canStock = true
        viewModel.retry()
        settled()

        assertNull(outcome.retryLabel)
        assertEquals(listOf("egg", "onion", "egg"), adjustments.map { it.inventoryItemId })
        assertEquals(adjustments[0], adjustments[2])
        assertEquals(1, stockings.map { it.transactionId }.distinct().size)
        assertEquals(1, records.size)
        // 引く・入れる・記録は、同じ印でまとめる。サーバーは、レシピの ID で始まる印だけを受け付ける。
        val sourceId = (adjustments.map { it.sourceId } + stockings.map { it.sourceId } + records.map { it.sourceId }).distinct().single()
        assertTrue(assertNotNull(sourceId).startsWith("r1:"))
    }

    // 元に戻すと、記録も消し、すでに使っていた作り置きを知らせる。
    @Test
    fun undoesEverything() = runWithMain {
        cook(putsInStock = true)
        viewModel.undo()
        settled()

        assertEquals(listOf(ConsumptionUndo(records.single().sourceId)), undos)
        assertEquals(listOf(records.single().sourceId), canceled)
        assertTrue(outcome.isUndone)
        assertFalse(outcome.canUndo)
        assertTrue(assertNotNull(outcome.unreturnedNotice("肉じゃが")).contains("肉じゃが"))
        assertNull(viewModel.state.value.stats?.label())
    }

    // 選ぶまで引かない材料は、選んだ先から引き、失敗したらやり直せる。
    @Test
    fun choosesAlternative() = runWithMain {
        cook()
        unreachable += "frozen"
        viewModel.choose(outcome.choices.single(), 0)
        settled()

        assertEquals(listOf("ねぎ"), outcome.failed.map { it.name })
        assertTrue(outcome.choices.isEmpty())

        unreachable.clear()
        viewModel.retry()
        settled()
        assertEquals(3, outcome.deductedCount)
    }

    // 量を直すとき：読めない量と在庫を超える量は送らず、換算の単位は在庫の単位にして送る。
    @Test
    fun correctsQuantity() = runWithMain {
        cook()

        suspend fun submit(text: String, unit: String = "個") {
            viewModel.startCorrection(outcome.deducted.first())
            viewModel.changeCorrection { it.withUnit(unit).copy(quantityText = text) }
            viewModel.submitCorrection()
            settled()
        }

        listOf("", "0", "5").forEach {
            submit(it)
            assertNotNull(viewModel.state.value.correction?.errorMessage, it)
        }
        submit("2")
        assertNull(viewModel.state.value.correction)
        assertTrue(corrections.isEmpty())

        submit("300", unit = "g")
        assertEquals(listOf("egg" to 3.0), corrections.map { it.inventoryItemId to it.quantity })
        assertEquals("3個" to "2個から直しました", outcome.deducted.first().run { amountText to note })
    }

    // 1行だけ戻しても、全体の「元に戻す」は残る。
    @Test
    fun returnsRow() = runWithMain {
        cook()
        viewModel.returnRow(outcome.deducted.first())
        settled()

        assertEquals(listOf("egg"), undos.single().inventoryItemIds)
        assertEquals(1, outcome.deductedCount)
        assertTrue(outcome.canUndo)
    }
}
