package app.recipion.shared.inventory

import androidx.room.Room
import app.recipion.shared.api.ApiException
import app.recipion.shared.localdb.LocalDatabase
import app.recipion.shared.localdb.buildLocalDatabase
import app.recipion.shared.shopping.OwnerScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.SerializationException
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

private const val T = "2026-12-27T00:00:00.000Z"
private val user = OwnerScope.User("u1")
private val body = """[{"inventoryItemId":"i1","ingredientId":"g1","name":"卵","displayName":null,"art":null,"categoryId":null,
    "quantity":0,"lots":[],"stockUnitCode":"count","stockUnitLabel":"個","trackingMode":"exact","defaultExpiryKind":null,
    "defaultStorage":null,"updatedAt":"$T"}]"""

class InventoryListLoaderTest {
    private val database: LocalDatabase = buildLocalDatabase(Room.inMemoryDatabaseBuilder<LocalDatabase>())
    private var respond: () -> String = { body }
    private val loader = InventoryListLoader(database) { respond() }

    @AfterTest
    fun close() = database.close()

    // 届かない・サーバーの失敗・読めない応答のときは控えを出し、ログインの問題のときは出さない。控えは、本人にだけ見せる。
    @Test
    fun fallsBackToCache() = runTest {
        data class Case(val error: Exception, val isOffline: Boolean)

        respond = { throw IOException() }
        assertFailsWith<IOException> { loader.load(user) }

        respond = { body }
        val items = loader.load(user, now = T).items
        assertEquals(listOf("卵"), items.map { it.name })

        listOf(
            Case(IOException(), isOffline = true),
            Case(ApiException("INTERNAL", 500, "失敗"), isOffline = false),
            Case(SerializationException("形が違う"), isOffline = false),
        ).forEach { case ->
            respond = { throw case.error }
            assertEquals(LoadedInventory(items, cachedAt = T, isOffline = case.isOffline), loader.load(user), "$case")
            assertFailsWith<Exception> { loader.load(OwnerScope.User("u2")) }
        }

        respond = { throw ApiException("AUTH_REQUIRED", 401, "ログインしてください") }
        assertFailsWith<ApiException> { loader.load(user) }

        loader.clear(user)
        assertNull(loader.cached(user))
    }
}
