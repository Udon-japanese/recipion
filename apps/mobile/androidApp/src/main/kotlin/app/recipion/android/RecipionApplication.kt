package app.recipion.android

import android.app.Application
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import app.recipion.shared.api.ApiSettings
import app.recipion.shared.api.RecipionApi
import app.recipion.shared.inventory.InventoryRepository
import app.recipion.shared.inventory.InventoryPurchaseSyncer
import app.recipion.shared.localdb.LocalDatabase
import app.recipion.shared.localdb.createLocalDatabase
import app.recipion.shared.recipe.RecipeRepository
import app.recipion.shared.report.ReportRemote
import app.recipion.shared.shopping.ShoppingMemoStore
import app.recipion.shared.shopping.ShoppingSyncer
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

// 画面が使う、アプリに1つずつの部品。
interface AppDependencies {
    val api: RecipionApi
    val shoppingSyncer: ShoppingSyncer
    val purchaseSyncer: InventoryPurchaseSyncer
    val inventoryRepository: InventoryRepository
    val recipeRepository: RecipeRepository
    val reports: ReportRemote
}

class RecipionApplication : Application(), AppDependencies {
    // Cloud のプロジェクト番号がないビルドでは、証明を取らない（サーバーは証明なしの枠で受ける）。
    private val attestation: PlayIntegrityAttestation? by lazy {
        BuildConfig.PLAY_CLOUD_PROJECT_NUMBER.takeIf { it != 0L }?.let { PlayIntegrityAttestation(this, it) }
    }

    override val api: RecipionApi by lazy {
        val dataStore = PreferenceDataStoreFactory.create { preferencesDataStoreFile("session") }

        RecipionApi(
            engine = OkHttp.create(),
            settings = ApiSettings(
                baseUrl = BuildConfig.API_BASE_URL,
                clientVersion = BuildConfig.VERSION_NAME,
                devOrigin = BuildConfig.API_BASE_URL.takeIf { BuildConfig.DEV_SERVER },
            ),
            tokenStore = KeystoreTokenStore(dataStore),
            attestation = { hash -> attestation?.token(hash) },
        )
    }

    private val localDatabase: LocalDatabase by lazy { createLocalDatabase(this) }

    override val shoppingSyncer: ShoppingSyncer by lazy {
        ShoppingSyncer(ShoppingMemoStore(localDatabase), api.shoppingSync)
    }

    override val purchaseSyncer: InventoryPurchaseSyncer by lazy {
        InventoryPurchaseSyncer(localDatabase, api.inventoryPurchases)
    }

    override val inventoryRepository: InventoryRepository by lazy {
        InventoryRepository(localDatabase, api.inventory)
    }

    override val recipeRepository: RecipeRepository by lazy {
        RecipeRepository(localDatabase, api.recipes)
    }

    override val reports: ReportRemote get() = api.reports

    override fun onCreate() {
        super.onCreate()

        attestation?.let { attestation ->
            MainScope().launch {
                try {
                    attestation.prepare()
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    // 送信のときに、もう一度準備を試す。
                }
            }
        }
    }
}
