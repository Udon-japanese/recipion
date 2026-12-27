package app.recipion.shared.inventory

import app.recipion.shared.api.FailureKind
import app.recipion.shared.api.failureKindOf
import app.recipion.shared.localdb.InventoryCacheRow
import app.recipion.shared.localdb.LocalDatabase
import app.recipion.shared.shopping.OwnerScope
import app.recipion.shared.shopping.isoTimestampNow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerializationException
import kotlin.coroutines.cancellation.CancellationException

fun interface InventoryListRemote {
    // 応答の JSON（GET /api/v1/inventory/items）。ログインが ownerScope の人でなければ、サーバーが断る。
    suspend fun fetch(ownerScope: OwnerScope.User): String
}

data class LoadedInventory(
    val items: List<InventoryItem>,
    // サーバーから取れず、端末の控えを使ったとき、控えた日時。
    val cachedAt: String? = null,
    val isOffline: Boolean = false,
)

// 在庫の一覧を読む。取れたら端末に控え、取れなければ控えを使う。
class InventoryListLoader(database: LocalDatabase, private val remote: InventoryListRemote) {
    private val dao = database.inventoryCache()

    // ログアウトで消したあとに、読み込み中だった一覧を書かない。
    private val mutex = Mutex()

    suspend fun cached(ownerScope: OwnerScope.User): LoadedInventory? {
        val row = dao.cache(ownerScope.key) ?: return null

        return try {
            LoadedInventory(decodeInventoryItems(row.payload), cachedAt = row.cachedAt)
        } catch (_: SerializationException) {
            // アプリの更新で、控えの形が合わなくなった。
            null
        }
    }

    suspend fun load(ownerScope: OwnerScope.User, now: String = isoTimestampNow()): LoadedInventory = mutex.withLock {
        try {
            val body = remote.fetch(ownerScope)
            val items = decodeInventoryItems(body)

            dao.putCache(InventoryCacheRow(ownerScope.key, cachedAt = now, payload = body))
            LoadedInventory(items)
        } catch (error: Throwable) {
            if (error is CancellationException) throw error

            val kind = failureKindOf(error)

            // ログインの状態が違うときは、この人の控えも出さない。
            if (kind == FailureKind.Account) throw error

            cached(ownerScope)?.copy(isOffline = kind == FailureKind.Offline) ?: throw error
        }
    }

    suspend fun clear(ownerScope: OwnerScope.User) = mutex.withLock { dao.deleteCache(ownerScope.key) }
}
