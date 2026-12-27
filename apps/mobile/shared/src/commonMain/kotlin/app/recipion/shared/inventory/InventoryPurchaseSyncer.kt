package app.recipion.shared.inventory

import app.recipion.shared.api.ApiException
import app.recipion.shared.config.apiErrorsData
import app.recipion.shared.config.inventoryData
import app.recipion.shared.localdb.InventoryPurchaseRow
import app.recipion.shared.localdb.LocalDatabase
import app.recipion.shared.shopping.OwnerScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlin.coroutines.cancellation.CancellationException

fun interface InventoryPurchaseSender {
    // 送った時点のログインが ownerScope の人でなければ、サーバーが断る。
    suspend fun send(ownerScope: OwnerScope.User, purchase: InventoryPurchase)
}

data class RejectedPurchase(val transactionId: String, val message: String)

data class PurchaseSyncResult(
    val syncedCount: Int = 0,
    // 途中で止めた理由・サーバーの失敗（なければ null）。控えは端末に残り、次の機会に送る。
    val problem: String? = null,
    // 内容で断られたもの（送り直しても、同じ結果になる）。
    val rejected: List<RejectedPurchase> = emptyList(),
)

internal fun InventoryPurchase.toRow(ownerScope: OwnerScope, createdAt: String) =
    InventoryPurchaseRow(transactionId, ownerScope.key, createdAt, Json.encodeToString(this))

private enum class FailureKind { Offline, Account, Server, Rejected }

// Web の classifyRequestError と同じ分け方。
private fun failureKindOf(error: Throwable): FailureKind = when {
    error !is ApiException -> FailureKind.Offline
    error.code == null || error.code in apiErrorsData.serverErrorCodes -> FailureKind.Server
    error.code in apiErrorsData.accountErrorCodes -> FailureKind.Account
    else -> FailureKind.Rejected
}

// 端末に貯めた購入を、在庫へ送る。画面とログアウトから同時に呼ばれても、重ねない。
class InventoryPurchaseSyncer(database: LocalDatabase, private val sender: InventoryPurchaseSender) {
    private val dao = database.inventoryPurchases()
    private val mutex = Mutex()

    fun watchCount(ownerScope: OwnerScope): Flow<Int> = dao.watchPurchaseCount(ownerScope.key)

    suspend fun countPending(ownerScope: OwnerScope): Int = dao.purchases(ownerScope.key).size

    // 在庫に入れずに、控えを消す。
    suspend fun discard(transactionId: String) = dao.deletePurchase(transactionId)

    suspend fun clear(ownerScope: OwnerScope.User) = dao.deletePurchases(ownerScope.key)

    // 古い順に送る。届かない・ログインの状態が違うときは、残りも同じ結果になるので止める。
    // 1件が断られても、残りは送る。
    suspend fun sync(ownerScope: OwnerScope.User): PurchaseSyncResult = mutex.withLock {
        val messages = inventoryData.purchaseSyncMessages
        val rejected = mutableListOf<RejectedPurchase>()
        var syncedCount = 0
        var serverFailureCount = 0

        for (row in dao.purchases(ownerScope.key)) {
            val purchase = Json.decodeFromString<InventoryPurchase>(row.payload)

            try {
                sender.send(ownerScope, purchase)
                dao.deletePurchase(row.transactionId)
                syncedCount++
            } catch (error: Throwable) {
                if (error is CancellationException) throw error

                when (failureKindOf(error)) {
                    FailureKind.Offline -> return@withLock PurchaseSyncResult(syncedCount, messages.offline, rejected)
                    FailureKind.Account -> return@withLock PurchaseSyncResult(syncedCount, messages.account, rejected)
                    FailureKind.Server -> serverFailureCount++
                    FailureKind.Rejected -> {
                        val message = messages.rejected
                            .replace("{reason}", error.message.orEmpty())
                            .replace("{name}", purchase.ingredientName)

                        rejected += RejectedPurchase(row.transactionId, message)
                    }
                }
            }
        }

        PurchaseSyncResult(
            syncedCount,
            messages.server.replace("{count}", "$serverFailureCount").takeIf { serverFailureCount > 0 },
            rejected,
        )
    }
}
