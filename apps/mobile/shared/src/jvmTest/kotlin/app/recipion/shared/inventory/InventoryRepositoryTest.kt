package app.recipion.shared.inventory

import androidx.lifecycle.viewModelScope
import androidx.room.Room
import app.recipion.shared.api.ApiException
import app.recipion.shared.api.Loaded
import app.recipion.shared.localdb.LocalDatabase
import app.recipion.shared.localdb.buildLocalDatabase
import app.recipion.shared.shopping.InventoryTrackingMode
import app.recipion.shared.shopping.OwnerScope
import app.recipion.shared.shopping.ShoppingItem
import app.recipion.shared.shopping.ShoppingItemStatus
import app.recipion.shared.shopping.ShoppingMemoStore
import app.recipion.shared.shopping.StockUnitCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.yield
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull

private const val T = "2026-12-27T00:00:00.000Z"
private val user = OwnerScope.User("u1")
private val body = """[{"inventoryItemId":"i1","ingredientId":"g1","name":"卵","displayName":null,"art":null,"categoryId":null,
    "quantity":0,"lots":[],"stockUnitCode":"count","stockUnitLabel":"個","trackingMode":"exact","defaultExpiryKind":null,
    "defaultStorage":null,"updatedAt":"$T"}]"""

class InventoryRepositoryTest {
    private val database: LocalDatabase = buildLocalDatabase(Room.inMemoryDatabaseBuilder<LocalDatabase>())
    private var respond: () -> String = { body }
    private var respondToAdjust: (InventoryAdjustment) -> String = { error("増減しない") }
    private val sentIds = mutableListOf<String>()
    private var respondToRegister: () -> Unit = {}
    private var respondToChange: (InventoryItemChange) -> String = { error("変えない") }
    private val changes = mutableListOf<InventoryItemChange>()
    private val deletedIds = mutableListOf<String>()
    private val registered = mutableListOf<InventoryRegistration>()
    private val remote = object : UnusedInventoryRemote() {
        override suspend fun fetch(ownerScope: OwnerScope.User) = respond()

        override suspend fun adjust(adjustment: InventoryAdjustment): String {
            sentIds += adjustment.transactionId
            return respondToAdjust(adjustment)
        }

        override suspend fun change(change: InventoryItemChange): String {
            changes += change
            return respondToChange(change)
        }

        override suspend fun delete(inventoryItemId: String) {
            deletedIds += inventoryItemId
        }

        override suspend fun register(ownerScope: OwnerScope.User, registration: InventoryRegistration) {
            registered += registration
            respondToRegister()
        }
    }
    private val repository = InventoryRepository(database, remote)

    @AfterTest
    fun close() = database.close()

    // 届かない・サーバーの失敗・読めない応答のときは控えを出し、ログインの問題のときは出さない。控えは、本人にだけ見せる。
    @Test
    fun fallsBackToCache() = runTest {
        data class Case(val error: Exception, val isOffline: Boolean)

        respond = { throw IOException() }
        assertFailsWith<IOException> { repository.load(user) }

        respond = { body }
        val items = repository.load(user, now = T).value
        assertEquals(listOf("卵"), items.map { it.name })

        listOf(
            Case(IOException(), isOffline = true),
            Case(ApiException("INTERNAL", 500, "失敗"), isOffline = false),
            Case(SerializationException("形が違う"), isOffline = false),
        ).forEach { case ->
            respond = { throw case.error }
            assertEquals(Loaded(items, cachedAt = T, isOffline = case.isOffline), repository.load(user), "$case")
            assertFailsWith<Exception> { repository.load(OwnerScope.User("u2")) }
        }

        respond = { throw ApiException("AUTH_REQUIRED", 401, "ログインしてください") }
        assertFailsWith<ApiException> { repository.load(user) }

        repository.clear(user)
        assertNull(repository.cached(user))
    }

    private fun adjustedBody(adjustment: InventoryAdjustment, quantity: Int) =
        """{"status":"applied","transactionId":"${adjustment.transactionId}","quantity":$quantity,"lots":[{"id":"l1","quantity":$quantity,
            "acquiredOn":"2026-12-27","storage":null,"expiresOn":null,"expiryKind":null,"expirySource":null,"purchaseUnit":null,"createdAt":"$T"}]}"""

    // 増減の応答の量を、一覧と、端末の控えの両方に入れる。
    @Test
    fun adjustUpdatesCache() = runTest {
        respondToAdjust = { adjustedBody(it, quantity = 6) }
        repository.load(user, now = T)

        val adjusted = repository.adjust(user, InventoryAdjustment("t1", "i1", 6.0, StockUnitCode.Count, InventoryOperation.Increase))

        assertEquals(6.0, adjusted.single().totalQuantity)
        assertEquals(Loaded(adjusted, cachedAt = T), repository.cached(user))
    }

    // 届いたか分からない失敗のあと、同じ内容なら同じ取引 ID、内容を変えるか、断られるか、読み直したあとは、新しい取引 ID で送る。
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun retriesWithSameTransactionId() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)

        var nextId = 0
        val viewModel = InventoryViewModel(
            user,
            repository,
            InventoryPurchaseSyncer(database) { _, _ -> },
            computation = dispatcher,
            createId = { "t${++nextId}" },
        )

        try {
            suspend fun press(text: String) {
                viewModel.changePanelQuantity(text)
                viewModel.adjust(InventoryOperation.Increase)
                viewModel.state.first { it.panel?.isRunning != true }
            }
            suspend fun refresh() {
                viewModel.refresh()
                viewModel.state.first { !it.isLoading && it.itemCount != null }
            }

            refresh()
            viewModel.openPanel("i1")
            viewModel.state.first { it.panel != null }

            respondToAdjust = { throw IOException() }
            press("2")
            press("2")
            press("3")
            refresh()
            press("3")
            respondToAdjust = { throw ApiException("CONFLICT", 409, "在庫数量が不足しています") }
            press("3")
            press("3")

            assertEquals(listOf("t1", "t1", "t3", "t4", "t4", "t6"), sentIds)
            assertEquals("在庫数量を変更できませんでした。在庫数量が不足しています", viewModel.state.value.panel?.errorMessage)

            respondToAdjust = { adjustedBody(it, quantity = 3) }
            press("3")

            assertEquals("3個", viewModel.state.value.panel?.stockLabel)
            assertEquals("1", viewModel.state.value.panel?.quantityText)
            // 送れた量だけを、次のチップに出す（「今ある分」と同じ量は、重ねて出さない）。
            assertEquals(mapOf("個" to listOf(3.0)), viewModel.state.first { it.panel?.memory?.amounts?.isNotEmpty() == true }.panel?.memory?.amounts)
            assertEquals(emptyList(), viewModel.state.value.panel?.rememberedPresets)
        } finally {
            // 残った処理が、Main を戻したあとに動かないように、終わるまで待つ。
            viewModel.viewModelScope.coroutineContext.job.cancelAndJoin()
            Dispatchers.resetMain()
        }
    }

    // 追加できたら、入力を空に戻し、一覧を読み直す。届いたか分からない失敗のあとは、入力を残し、同じ取引 ID で送り直す。
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun registersAndRetries() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)

        var nextId = 0
        val viewModel = InventoryViewModel(
            user,
            repository,
            InventoryPurchaseSyncer(database) { _, _ -> },
            computation = dispatcher,
            createId = { "t${++nextId}" },
        )

        try {
            suspend fun press(quantity: String) {
                viewModel.changeRegistrationDraft { it.copy(quantityText = quantity) }
                viewModel.register()
                viewModel.state.first { !it.registration.isSubmitting }
            }

            viewModel.refresh()
            viewModel.state.first { !it.isLoading && it.itemCount != null }
            viewModel.openRegistration()
            viewModel.renameRegistration("鶏もも肉")

            respondToRegister = { throw IOException() }
            press("300")
            press("300")
            press("400")
            assertEquals("400", viewModel.state.value.registration.draft.quantityText)

            respondToRegister = {}
            respond = { "[]" }
            viewModel.changeRegistrationDraft { it.withPurchaseUnit(PurchaseUnitDraft("パック", "200", "g")) }
            press("400")

            assertEquals(listOf("t1", "t1", "t3", "t4"), registered.map { it.transactionId })
            assertEquals(listOf("鶏もも肉 400g"), viewModel.state.value.registration.added)
            assertEquals("", viewModel.state.value.registration.draft.name)
            viewModel.state.first { it.itemCount == 0 }

            // 決めた換算は、買い物メモの記憶になり、次の候補に出る（自明な換算は残さない）。
            viewModel.renameRegistration("鶏もも肉")
            val next = viewModel.state.first { it.registration.draft.purchaseUnitCandidates.isNotEmpty() }.registration.draft
            assertEquals(listOf(PurchaseUnit("パック", 200.0, "g")), next.purchaseUnitCandidates)
            assertEquals("", next.purchaseUnit.quantityText)
            viewModel.renameRegistration("")
            viewModel.state.first { it.registration.draft.purchaseUnitCandidates.isEmpty() }

            viewModel.closeRegistration()
            assertEquals(InventoryRegistrationSheet(), viewModel.state.value.registration)
        } finally {
            viewModel.viewModelScope.coroutineContext.job.cancelAndJoin()
            Dispatchers.resetMain()
        }
    }

    // 食材を変えると、一覧と控えの、応答にある欄だけが変わる。誤りは送らず、失敗したらフォームを残す。消すと、パネルも閉じる。
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun changesItem() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)

        val viewModel = InventoryViewModel(user, repository, InventoryPurchaseSyncer(database) { _, _ -> }, computation = dispatcher)
        val panel = { viewModel.state.value.panel }

        try {
            suspend fun submit(form: InventoryItemForm) {
                viewModel.showItemForm(form)
                viewModel.submitItemForm()
                viewModel.state.first { it.panel?.isRunning != true }
            }

            viewModel.refresh()
            viewModel.state.first { !it.isLoading && it.itemCount != null }
            viewModel.openPanel("i1")
            viewModel.state.first { it.panel != null }

            submit(InventoryItemForm.Rename("あ".repeat(51)))
            assertEquals("名前は50文字までにしてください", panel()?.errorMessage)
            assertEquals(emptyList<InventoryItemChange>(), changes)

            respondToChange = { throw IOException() }
            submit(InventoryItemForm.Category("other"))
            assertEquals(InventoryItemForm.Category("other"), panel()?.form)

            respondToChange = { """{"inventoryItemId":"i1","displayName":"平飼いの卵"}""" }
            submit(InventoryItemForm.Rename(" 平飼いの卵 "))
            respondToChange = { """{"inventoryItemId":"i1","trackingMode":"presence","quantity":1,"lots":[]}""" }
            submit(InventoryItemForm.Tracking(InventoryTrackingMode.Presence, quantityText = "読めない"))
            respondToChange = { """{"inventoryItemId":"i1","trackingMode":"exact","quantity":6,"lots":[]}""" }
            submit(InventoryItemForm.Tracking(InventoryTrackingMode.Exact, quantityText = "6"))

            assertEquals(
                listOf(
                    SetInventoryItemCategory("i1", "other"),
                    RenameInventoryItem("i1", "平飼いの卵"),
                    ChangeTrackingMode("i1", InventoryTrackingMode.Presence),
                    ChangeTrackingMode("i1", InventoryTrackingMode.Exact, currentQuantity = 6.0),
                ),
                changes,
            )
            assertNull(panel()?.form)
            assertEquals(panel()?.item, repository.cached(user)?.value?.single())
            assertEquals("平飼いの卵" to InventoryTrackingMode.Exact, panel()?.item?.let { it.displayName to it.trackingMode })

            viewModel.deleteItem()
            viewModel.state.first { it.panel == null && it.itemCount == 0 }
            assertEquals(listOf("i1"), deletedIds)
            assertEquals(emptyList(), repository.cached(user)?.value)
        } finally {
            viewModel.viewModelScope.coroutineContext.job.cancelAndJoin()
            Dispatchers.resetMain()
        }
    }

    private fun lotJson(id: String, quantity: Int, expiresOn: String? = null, purchaseUnit: String = "null") =
        """{"id":"$id","quantity":$quantity,"acquiredOn":"2026-12-20","storage":null,"expiresOn":${expiresOn?.let { "\"$it\"" }},"expiryKind":null,
            "expirySource":${expiresOn?.let { "\"entered\"" }},"purchaseUnit":$purchaseUnit,"createdAt":"$T"}"""

    // 入れた分を直す：増減はその分だけに送る。直したところだけを送り、入れた期限と換算を覚える。使い切ったら、フォームを閉じる。
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun editsLot() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)

        val viewModel = InventoryViewModel(user, repository, InventoryPurchaseSyncer(database) { _, _ -> }, computation = dispatcher)
        val panel = { checkNotNull(viewModel.state.value.panel) }
        val form = { panel().form as? InventoryItemForm.EditLot }
        val adjustments = mutableListOf<InventoryAdjustment>()
        val grams = """{"label":"個","quantity":60,"quantityUnitLabel":"g"}"""

        fun stock(vararg lots: String) = """"quantity":1,"lots":[${lots.joinToString(",")}]"""

        try {
            suspend fun finish() = viewModel.state.first { it.panel?.isRunning != true }

            suspend fun use(text: String, vararg left: String) {
                respondToAdjust = {
                    adjustments += it
                    """{"status":"applied","transactionId":"${it.transactionId}",${stock(*left)}}"""
                }
                viewModel.changePanelQuantity(text)
                viewModel.adjust(InventoryOperation.Decrease)
                finish()
            }

            viewModel.refresh()
            viewModel.state.first { !it.isLoading && it.itemCount != null }
            viewModel.openPanel("i1")
            viewModel.state.first { it.panel != null }
            use("1", lotJson("l1", 3), lotJson("l2", 2))
            assertNull(adjustments.last().allocations)

            viewModel.showItemForm(panel().editForm("l2"))
            assertEquals(2.0, panel().total)
            use("1", lotJson("l1", 3), lotJson("l2", 1))
            assertEquals(listOf(LotAllocation("l2", 1.0)), adjustments.last().allocations)
            assertEquals(1.0, form()?.lot?.quantity)

            viewModel.submitItemForm()
            assertNull(form())
            assertEquals(emptyList<InventoryItemChange>(), changes)

            viewModel.showItemForm(panel().editForm("l2")?.let { it.copy(expiry = it.expiry.withDate("2026-12-30")) })
            respondToChange = { """{"inventoryItemId":"i1",${stock(lotJson("l1", 3), lotJson("l2", 1, "2026-12-30"))}}""" }
            viewModel.submitItemForm()
            finish()
            viewModel.showItemForm(panel().editForm("l2")?.copy(purchaseUnit = PurchaseUnitDraft("個", "60", "g"), savesAsDefault = true))
            respondToChange = { """{"inventoryItemId":"i1",${stock(lotJson("l1", 3), lotJson("l2", 1, "2026-12-30", grams))}}""" }
            viewModel.submitItemForm()
            finish()
            viewModel.showItemForm(panel().editForm("l2")?.let { it.copy(purchaseUnit = it.purchaseUnit.copy(quantityText = "")) })
            viewModel.submitItemForm()
            finish()

            assertEquals(
                listOf(
                    """{"lotId":"l2","expiresOn":"2026-12-30","expirySource":"entered","expiryKind":null,"storage":null,"saveAsIngredientDefault":false}""",
                    """{"lotId":"l2","expiresOn":"2026-12-30","expirySource":"entered","expiryKind":null,"storage":null,"saveAsIngredientDefault":true,"purchaseUnit":{"label":"個","quantity":60.0,"quantityUnitLabel":"g"}}""",
                    """{"lotId":"l2","expiresOn":"2026-12-30","expirySource":"entered","expiryKind":null,"storage":null,"saveAsIngredientDefault":false,"purchaseUnit":null}""",
                ),
                changes.map { Json.encodeToString(it as UpdateInventoryLot) },
            )
            val memory = repository.amountMemory(user, "卵")
            assertEquals(10, memory.learnedDays)
            assertEquals(listOf(PurchaseUnit("個", 60.0, "g")), memory.purchaseUnits)

            viewModel.showItemForm(panel().editForm("l2"))
            use("1", lotJson("l1", 3))
            assertNull(form())
            assertEquals(3.0, panel().total)
        } finally {
            viewModel.viewModelScope.coroutineContext.job.cancelAndJoin()
            Dispatchers.resetMain()
        }
    }

    // 使い切っても、パネルを開いている間は行を残し、並びも動かさない。閉じたらかくし、読み直したら並べ直す。見せ方は、次に開いたときも同じ。
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun keepsRowsInPlace() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)

        fun open() = InventoryViewModel(user, repository, InventoryPurchaseSyncer(database) { _, _ -> }, computation = dispatcher)

        fun itemJson(id: String, lots: String) = Json.parseToJsonElement(body).jsonArray.single().jsonObject
            .plus(mapOf("inventoryItemId" to JsonPrimitive(id), "name" to JsonPrimitive(id), "lots" to Json.parseToJsonElement(lots)))
            .let(::JsonObject)

        val viewModel = open()

        // 並べ替えは、画面のスレッドの外で行うので、終わるのを待つ。
        suspend fun assertRows(vararg names: String, total: Double) {
            val rows = viewModel.state.map { state -> state.arrangement.sections.flatMap { it.tiles } }
                .first { tiles -> tiles.sumOf { it.quantity } == total && (total > 1 || tiles.size == names.size) }

            assertEquals(names.toList(), rows.map { it.name })
        }

        try {
            suspend fun refresh() {
                viewModel.refresh()
                viewModel.state.first { !it.isLoading && it.itemCount != null }
            }

            suspend fun use(text: String, left: String) {
                respondToAdjust = { """{"status":"applied","transactionId":"${it.transactionId}","quantity":1,"lots":$left}""" }
                viewModel.changePanelQuantity(text)
                viewModel.adjust(InventoryOperation.Decrease)
                viewModel.state.first { it.panel?.isRunning != true }
            }

            val soon = lotJson("l1", 1, "2026-12-28")
            val later = lotJson("l2", 1, "2027-12-28")

            respond = { "[${itemJson("a", "[$soon,$later]")},${itemJson("b", "[${lotJson("l3", 1, "2027-06-01")}]")}]" }
            refresh()
            assertRows("a", "b", total = 3.0)

            viewModel.openPanel("a")
            viewModel.state.first { it.panel != null }
            use("1", left = "[$later]")
            assertRows("a", "b", total = 2.0)

            viewModel.setHideOutOfStock(true)
            use("1", left = "[]")
            assertRows("a", "b", total = 1.0)
            viewModel.closePanel()
            assertRows("b", total = 1.0)

            viewModel.setHideOutOfStock(false)
            respond = { "[${itemJson("a", "[$later]")},${itemJson("b", "[${lotJson("l3", 1, "2027-06-01")}]")}]" }
            refresh()
            assertRows("b", "a", total = 2.0)

            viewModel.groupBy(InventoryGroupBy.Kana)
            viewModel.setHideOutOfStock(true)
            // 保存は裏で行うので、書き終わるのを待つ。
            while (repository.listSettings() != InventoryListSettings(InventoryGroupBy.Kana, hideOutOfStock = true)) yield()
            val reopened = open()
            reopened.refresh()
            reopened.state.first { !it.isLoading }
            assertEquals(viewModel.state.value.settings, reopened.state.value.settings)
            reopened.viewModelScope.coroutineContext.job.cancelAndJoin()
        } finally {
            viewModel.viewModelScope.coroutineContext.job.cancelAndJoin()
            Dispatchers.resetMain()
        }
    }

    // 内訳の行の文字。数えない食材には、量と換算を書かない。
    @Test
    fun describesLots() {
        data class Case(val lot: InventoryLot, val mode: InventoryTrackingMode, val stock: String, val detail: String, val badge: String?)

        val lot = InventoryLot("l1", 3.0, null, null, null, false, T, "2026-10-01")
        val chilled = lot.copy(storage = InventoryStorage.Fridge, purchaseUnit = PurchaseUnit("個", 110.0, "g"))

        listOf(
            Case(lot, InventoryTrackingMode.Exact, "3個", "", null),
            Case(
                chilled.copy(expiresOn = "2027-01-05", expiryKind = ExpiryKind.BestBefore, isExpiryEstimated = true),
                InventoryTrackingMode.Estimated,
                "冷蔵・約 3個",
                "1個＝110g・賞味期限 約 1/5",
                null,
            ),
            Case(lot.copy(expiresOn = "2026-12-28"), InventoryTrackingMode.Exact, "3個", "期限 12/28", "明日"),
            Case(chilled.copy(expiryKind = ExpiryKind.None), InventoryTrackingMode.Presence, "冷蔵", "期限なし", null),
        ).forEach { case ->
            val item = InventoryItem("i1", "鶏もも肉", null, null, listOf(case.lot), StockUnitCode.Count, "個", case.mode, null)
            val line = InventoryPanel(item).lotLines(today = "2026-12-27").single()

            assertEquals(
                listOf("10/1に入れた分", case.stock, case.detail, case.badge),
                listOf(line.label, line.stockLabel, line.detailLabel, line.badge?.text),
                "$case",
            )
        }
    }

    // kg で打った量は g にして送る。「今ある分」は、打っている単位の数。読めない・0 の量は送らない。
    @Test
    fun panelConvertsLargerUnits() {
        val lot = InventoryLot("l1", 1500.0, null, null, null, false, T, "2026-12-01")
        val item = InventoryItem("i1", "米", null, null, listOf(lot), StockUnitCode.Gram, "g", InventoryTrackingMode.Estimated, null)
        val panel = InventoryPanel(item, unitLabel = "kg")

        assertEquals("約 1.5kg", panel.stockLabel)
        assertEquals(PurchaseUnitDraft("個", "", "g"), panel.editForm("l1")?.purchaseUnit)
        assertEquals("1.5", panel.fixedPresets.first().text)
        assertEquals(StockQuantityInput.Valid(500.0), panel.copy(quantityText = "0.5").stockQuantity())
        assertIs<StockQuantityInput.Invalid>(panel.copy(quantityText = "").stockQuantity())
        assertIs<StockQuantityInput.Invalid>(panel.copy(quantityText = "0").stockQuantity())
    }

    // 打った量は、別名でも同じ食材として、単位ごとに新しい順に3つ。単位の好みと合わせて、ログアウトで消す。
    @Test
    fun amountMemory() = runTest {
        respondToAdjust = { adjustedBody(it, quantity = 6) }
        repository.load(user)
        for (amount in listOf(1.0, 2.0, 3.0, 1.0, 4.0)) {
            repository.adjust(user, InventoryAdjustment("t", "i1", amount, StockUnitCode.Count, InventoryOperation.Increase), TypedAmount("しょうゆ", "ml", amount))
        }
        repository.rememberUnit(user, "醤油", "L")

        val memory = repository.amountMemory(user, "醤油")

        assertEquals(mapOf("ml" to listOf(4.0, 1.0, 3.0)), memory.amounts)
        assertEquals("L", memory.preferredUnit("ml"))
        assertEquals("g", memory.preferredUnit("g"))
        assertEquals(AmountMemory(), repository.amountMemory(OwnerScope.User("u2"), "醤油"))

        repository.clear(user)
        assertEquals(AmountMemory(), repository.amountMemory(user, "醤油"))
    }

    // 入れた期限は、食材ごとに新しい5件を覚え、在庫への追加と購入の確定の目安に使う。ほかの人には使わず、ログアウトで消す。
    @Test
    fun learnsEnteredExpiries() = runTest {
        suspend fun enter(name: String, expiresOn: String, source: ExpirySource = ExpirySource.Entered) = repository.register(
            user,
            InventoryRegistrationDraft(name = name).toRegistration("t", "2026-12-01").copy(lot = InventoryLotInput("2026-12-01", expiresOn, expirySource = source)),
        )

        for (day in listOf("02", "02", "02", "02", "02", "11", "11", "11")) enter("たまご", "2026-12-$day")
        enter("卵", "2026-12-31", ExpirySource.Estimated)
        assertEquals(10, repository.amountMemory(user, "卵").learnedDays)

        respond = { body.replace(""""defaultStorage":null""", """"defaultStorage":"room"""").replace(""""defaultExpiryKind":null""", """"defaultExpiryKind":"use-by"""") }
        repository.load(user)
        val personalExpiryOf = repository.personalExpiries(user)
        assertEquals(PersonalExpiry(10, ExpiryKind.UseBy, InventoryStorage.Room), personalExpiryOf("たまご"))
        assertEquals(PersonalExpiry(), personalExpiryOf("玉ねぎ"))

        val store = ShoppingMemoStore(database)
        store.put(user, listOf(ShoppingItem("s1", "卵", 1.0, "個", null, null, null, null, null, null, ShoppingItemStatus.Checked, 0.0, T, T)))
        store.confirmPurchase(user, now = T, personalExpiryOf)
        val lot = Json.decodeFromString<InventoryPurchase>(database.inventoryPurchases().purchases(user.key).single().payload).lot
        assertEquals(InventoryLotInput("2026-12-27", "2027-01-06", ExpiryKind.UseBy, ExpirySource.Estimated), lot)

        assertNull(repository.amountMemory(OwnerScope.User("u2"), "卵").learnedDays)
        repository.clear(user)
        assertEquals(PersonalExpiry(), repository.personalExpiries(user)("卵"))
    }

    // 1個＝110g なら、g で打てる。量れない単位になったら、在庫の単位に戻す。チップで入れた量は覚えない。
    @Test
    fun panelUsesLotUnits() {
        val lot = InventoryLot("l1", 3.0, null, null, null, false, T, "2026-12-01", PurchaseUnit("個", 110.0, "g"))
        val item = InventoryItem("i1", "鶏もも肉", null, null, listOf(lot), StockUnitCode.Count, "個", InventoryTrackingMode.Exact, null)
        val panel = InventoryPanel(item)
        val inGrams = panel.withUnit("g").copy(quantityText = "220")

        assertEquals(listOf("個", "g"), panel.unitOptions)
        assertEquals("3個（330g）", inGrams.stockLabel)
        assertEquals(StockQuantityInput.Valid(2.0), inGrams.stockQuantity())
        assertEquals(StockQuantityInput.Valid(2.0), inGrams.copy(unitLabel = "kg", quantityText = "0.22").stockQuantity())
        assertEquals(TypedAmount("鶏もも肉", "g", 220.0), inGrams.amountToRemember())

        assertNull(panel.withFixedPreset(panel.fixedPresets.first()).amountToRemember())

        val withoutUnit = inGrams.withItem(item.copy(lots = listOf(lot.copy(purchaseUnit = null))))
        assertEquals("個" to "1", withoutUnit.unitLabel to withoutUnit.quantityText)
    }
}
