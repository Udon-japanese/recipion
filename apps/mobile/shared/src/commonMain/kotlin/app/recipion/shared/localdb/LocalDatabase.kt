package app.recipion.shared.localdb

import androidx.room.AutoMigration
import androidx.room.ConstructedBy
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.room.Upsert
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow

// 端末の DB。持ち主（ownerScope）は "guest" か "user:<ID>"。
// 買い物メモの行は、6種類とも1つの表に、中身の JSON のまま入れる（サーバーとの同期と同じ形。形を変えても、表を作り直さない）。

@Entity(tableName = "shopping_record", primaryKeys = ["ownerScope", "kind", "id"])
data class ShoppingRecordRow(
    val ownerScope: String,
    val kind: String,
    val id: String,
    val data: String,
)

// 送っていない行の印（どの行か、だけ。送るときに、そのときの行を読む）。
@Entity(tableName = "shopping_outbox", primaryKeys = ["ownerScope", "kind", "id"])
data class ShoppingOutboxRow(
    val ownerScope: String,
    val kind: String,
    val id: String,
    // 書くたびに変わる印。送っている間に、また書かれたら、送り終えても印を外さない。
    val changeId: String,
)

// 行ごとの、知っているサーバーの版と、届いたか分からない変更。
@Entity(tableName = "shopping_version", primaryKeys = ["ownerScope", "kind", "id"])
data class ShoppingVersionRow(
    val ownerScope: String,
    val kind: String,
    val id: String,
    val version: Long,
    // JSON の文字列の配列。
    val unackedChangeIds: String,
)

// 受け取り済みの版。
@Entity(tableName = "shopping_sync_state", primaryKeys = ["ownerScope"])
data class ShoppingSyncStateRow(
    val ownerScope: String,
    val cursor: Long,
)

// 購入を確定して、まだ在庫へ送っていないもの。payload は、送る中身の JSON（確定したときのまま送る）。
@Entity(tableName = "inventory_purchase_outbox")
data class InventoryPurchaseRow(
    @PrimaryKey val transactionId: String,
    val ownerScope: String,
    val createdAt: String,
    val payload: String,
)

// 最後に読めた在庫の一覧（サーバーの応答の JSON のまま）。
@Entity(tableName = "inventory_cache")
data class InventoryCacheRow(
    @PrimaryKey val ownerScope: String,
    val cachedAt: String,
    val payload: String,
)

@Dao
interface InventoryCacheDao {
    @Query("SELECT * FROM inventory_cache WHERE ownerScope = :ownerScope")
    suspend fun cache(ownerScope: String): InventoryCacheRow?

    @Upsert
    suspend fun putCache(row: InventoryCacheRow)

    @Query("DELETE FROM inventory_cache WHERE ownerScope = :ownerScope")
    suspend fun deleteCache(ownerScope: String)
}

@Dao
interface InventoryPurchaseDao {
    // 同じときに確定したものは、入れた順（rowid）。
    @Query("SELECT * FROM inventory_purchase_outbox WHERE ownerScope = :ownerScope ORDER BY createdAt, rowid")
    suspend fun purchases(ownerScope: String): List<InventoryPurchaseRow>

    @Query("SELECT COUNT(*) FROM inventory_purchase_outbox WHERE ownerScope = :ownerScope")
    fun watchPurchaseCount(ownerScope: String): Flow<Int>

    @Insert
    suspend fun addPurchases(rows: List<InventoryPurchaseRow>)

    @Query("UPDATE inventory_purchase_outbox SET ownerScope = :to WHERE ownerScope = :from")
    suspend fun reassignPurchases(from: String, to: String)

    @Query("DELETE FROM inventory_purchase_outbox WHERE transactionId = :transactionId")
    suspend fun deletePurchase(transactionId: String)

    @Query("DELETE FROM inventory_purchase_outbox WHERE ownerScope = :ownerScope")
    suspend fun deletePurchases(ownerScope: String)
}

@Dao
interface ShoppingDao {
    @Query("SELECT * FROM shopping_record WHERE ownerScope = :ownerScope")
    suspend fun records(ownerScope: String): List<ShoppingRecordRow>

    @Query("SELECT * FROM shopping_record WHERE ownerScope = :ownerScope")
    fun watchRecords(ownerScope: String): Flow<List<ShoppingRecordRow>>

    @Query("SELECT * FROM shopping_record WHERE ownerScope = :ownerScope AND kind = :kind AND id = :id")
    suspend fun record(ownerScope: String, kind: String, id: String): ShoppingRecordRow?

    @Upsert
    suspend fun putRecords(rows: List<ShoppingRecordRow>)

    @Query("DELETE FROM shopping_record WHERE ownerScope = :ownerScope AND kind = :kind AND id = :id")
    suspend fun deleteRecord(ownerScope: String, kind: String, id: String)

    @Query("DELETE FROM shopping_record WHERE ownerScope = :ownerScope")
    suspend fun deleteRecords(ownerScope: String)

    @Query("SELECT * FROM shopping_outbox WHERE ownerScope = :ownerScope LIMIT :limit")
    suspend fun outbox(ownerScope: String, limit: Int): List<ShoppingOutboxRow>

    @Query("SELECT * FROM shopping_outbox WHERE ownerScope = :ownerScope")
    suspend fun allOutbox(ownerScope: String): List<ShoppingOutboxRow>

    @Query("SELECT * FROM shopping_outbox WHERE ownerScope = :ownerScope AND kind = :kind AND id = :id")
    suspend fun outboxEntry(ownerScope: String, kind: String, id: String): ShoppingOutboxRow?

    @Query("SELECT COUNT(*) FROM shopping_outbox WHERE ownerScope = :ownerScope")
    fun watchOutboxCount(ownerScope: String): Flow<Int>

    @Query("SELECT COUNT(*) FROM shopping_outbox WHERE ownerScope = :ownerScope")
    suspend fun outboxCount(ownerScope: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putOutbox(rows: List<ShoppingOutboxRow>)

    @Query("DELETE FROM shopping_outbox WHERE ownerScope = :ownerScope AND kind = :kind AND id = :id")
    suspend fun deleteOutboxEntry(ownerScope: String, kind: String, id: String)

    @Query("DELETE FROM shopping_outbox WHERE ownerScope = :ownerScope")
    suspend fun deleteOutbox(ownerScope: String)

    @Query("SELECT * FROM shopping_version WHERE ownerScope = :ownerScope AND kind = :kind AND id = :id")
    suspend fun version(ownerScope: String, kind: String, id: String): ShoppingVersionRow?

    @Upsert
    suspend fun putVersions(rows: List<ShoppingVersionRow>)

    @Query("DELETE FROM shopping_version WHERE ownerScope = :ownerScope")
    suspend fun deleteVersions(ownerScope: String)

    @Query("SELECT cursor FROM shopping_sync_state WHERE ownerScope = :ownerScope")
    suspend fun cursor(ownerScope: String): Long?

    @Upsert
    suspend fun putSyncState(row: ShoppingSyncStateRow)

    @Query("DELETE FROM shopping_sync_state WHERE ownerScope = :ownerScope")
    suspend fun deleteSyncState(ownerScope: String)
}

@Database(
    entities = [
        ShoppingRecordRow::class,
        ShoppingOutboxRow::class,
        ShoppingVersionRow::class,
        ShoppingSyncStateRow::class,
        InventoryPurchaseRow::class,
        InventoryCacheRow::class,
    ],
    version = 3,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3)],
)
@ConstructedBy(LocalDatabaseConstructor::class)
abstract class LocalDatabase : RoomDatabase() {
    abstract fun shopping(): ShoppingDao

    abstract fun inventoryCache(): InventoryCacheDao

    abstract fun inventoryPurchases(): InventoryPurchaseDao
}

// Room のコンパイラーが、各ターゲットの actual を作る。
@Suppress("KotlinNoActualForExpect")
expect object LocalDatabaseConstructor : RoomDatabaseConstructor<LocalDatabase> {
    override fun initialize(): LocalDatabase
}

fun buildLocalDatabase(builder: RoomDatabase.Builder<LocalDatabase>): LocalDatabase =
    builder
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .build()
