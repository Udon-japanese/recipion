package app.recipion.shared.api

import app.recipion.shared.api.gen.Profile
import app.recipion.shared.api.gen.auth.GetSession200Response
import app.recipion.shared.api.gen.auth.SendEmailVerificationOTPRequest
import app.recipion.shared.api.gen.auth.SignInWithEmailOTPRequest
import app.recipion.shared.attestation.SendCodeAttestation
import app.recipion.shared.attestation.sendCodeRequestHash
import app.recipion.shared.auth.authErrorMessage
import app.recipion.shared.inventory.ChangeStockUnit
import app.recipion.shared.inventory.ChangeTrackingMode
import app.recipion.shared.inventory.ConsumptionCorrection
import app.recipion.shared.inventory.ConsumptionUndo
import app.recipion.shared.inventory.InventoryAdjustment
import app.recipion.shared.inventory.InventoryItemChange
import app.recipion.shared.inventory.InventoryRegistration
import app.recipion.shared.inventory.InventoryRemote
import app.recipion.shared.inventory.InventoryPurchaseSender
import app.recipion.shared.inventory.MadeRecipeStocking
import app.recipion.shared.inventory.RenameInventoryItem
import app.recipion.shared.inventory.SetInventoryItemCategory
import app.recipion.shared.inventory.UpdateInventoryLot
import app.recipion.shared.recipe.RecipeCookRecord
import app.recipion.shared.recipe.RecipeCookRequest
import app.recipion.shared.recipe.ApplyParentChangesRequest
import app.recipion.shared.recipe.RecipeDraftCheckRequest
import app.recipion.shared.recipe.RecipeDraftSaveRequest
import app.recipion.shared.recipe.RecipeRemote
import app.recipion.shared.recipe.RecipeShoppingRequest
import app.recipion.shared.report.ReportRemote
import app.recipion.shared.report.ReportTarget
import app.recipion.shared.shopping.OwnerScope
import app.recipion.shared.shopping.ShoppingPushRecord
import app.recipion.shared.shopping.ShoppingPushResult
import app.recipion.shared.shopping.ShoppingSyncPage
import app.recipion.shared.shopping.ShoppingSyncRemote
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject

data class ApiSettings(
    val baseUrl: String,
    val clientVersion: String,
    // 開発サーバーは sec-fetch-mode を足すため、Better Auth が Origin を確かめる。
    val devOrigin: String? = null,
)

interface TokenStore {
    suspend fun read(): String?

    suspend fun write(token: String)

    // ログインしている人の ID（端末のメモの持ち主。オフラインで起動しても分かるように、トークンと一緒に覚える）。
    suspend fun readUserId(): String?

    suspend fun writeUserId(userId: String)

    // トークンと ID の両方を消す。
    suspend fun clear()
}

class ApiException(val code: String?, val status: Int, message: String) : Exception(message)

@Serializable
private data class ShoppingPushRequest(val expectedUserId: String, val records: List<ShoppingPushRecord>)

@Serializable
private data class ShoppingPushResponse(val results: List<ShoppingPushResult>)

private const val CLIENT_HEADER = "x-recipion-client"
private const val INTEGRITY_HEADER = "x-recipion-integrity"
private const val SET_AUTH_TOKEN_HEADER = "set-auth-token"
private const val AUTH_PATH_PREFIX = "/api/auth/"
private const val INVENTORY_PATH = "/api/v1/inventory"
private const val INVENTORY_ADJUSTMENTS_PATH = "$INVENTORY_PATH/adjustments"
private const val INVENTORY_ITEMS_PATH = "$INVENTORY_PATH/items"
private const val INVENTORY_PURCHASES_PATH = "$INVENTORY_PATH/purchases"
private const val INGREDIENT_DICTIONARY_PATH = "/api/v1/ingredients/dictionary"
private const val RECIPES_PATH = "/api/v1/recipes"
private const val REPORTS_PATH = "/api/v1/reports"
private const val SHOPPING_SYNC_PATH = "/api/v1/shopping/sync/"

class RecipionApi(
    engine: HttpClientEngine,
    private val settings: ApiSettings,
    private val tokenStore: TokenStore,
    private val attestation: SendCodeAttestation = SendCodeAttestation { null },
) {
    private val json = Json { ignoreUnknownKeys = true }

    private val client = HttpClient(engine) {
        expectSuccess = false
        install(ContentNegotiation) { json(json) }
        defaultRequest {
            url(settings.baseUrl)
            header(CLIENT_HEADER, "android/${settings.clientVersion}")
            settings.devOrigin?.let { header("Origin", it) }
        }
    }

    private val updateRequiredState = MutableStateFlow(false)

    val updateRequired: StateFlow<Boolean> = updateRequiredState.asStateFlow()

    suspend fun hasSession(): Boolean = tokenStore.read() != null

    suspend fun sendCode(email: String) {
        val integrity = attestationToken(email)

        send(AUTH_PATH_PREFIX + "email-otp/send-verification-otp") { path ->
            client.post(path) {
                jsonBody(SendEmailVerificationOTPRequest(email = email, type = SendEmailVerificationOTPRequest.Type.SIGN_IN))
                integrity?.let { header(INTEGRITY_HEADER, it) }
            }
        }
    }

    // 証明が取れなくても、送信は止めない（サーバーが証明なしの枠で受ける）。
    private suspend fun attestationToken(email: String): String? =
        try {
            attestation.token(sendCodeRequestHash(email))
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }

    suspend fun signIn(email: String, otp: String) {
        val response = send(AUTH_PATH_PREFIX + "sign-in/email-otp") { path ->
            client.post(path) { jsonBody(SignInWithEmailOTPRequest(email = email, otp = otp)) }
        }

        if (response.headers[SET_AUTH_TOKEN_HEADER] == null) {
            throw ApiException(code = null, status = response.status.value, message = authErrorMessage(null, null))
        }

        fetchUserId()
    }

    suspend fun userId(): String? = tokenStore.readUserId()

    // トークンだけがあって ID を覚えていない（ID を覚える前の版でログインした）ときに、取り直す。
    suspend fun fetchUserId(): String {
        val body = send(AUTH_PATH_PREFIX + "get-session") { path -> client.get(path) { withToken() } }.bodyAsText()
        val session = runCatching { json.decodeFromString<GetSession200Response>(body) }.getOrNull()

        if (session == null) {
            tokenStore.clear()
            throw ApiException(code = null, status = 401, message = authErrorMessage(null, null))
        }

        tokenStore.writeUserId(session.user.id)

        return session.user.id
    }

    val shoppingSync: ShoppingSyncRemote = object : ShoppingSyncRemote {
        override suspend fun push(ownerScope: OwnerScope.User, records: List<ShoppingPushRecord>): List<ShoppingPushResult> =
            json.decodeFromString<ShoppingPushResponse>(
                send(SHOPPING_SYNC_PATH + "push") { path ->
                    client.post(path) {
                        withToken()
                        jsonBody(ShoppingPushRequest(expectedUserId = ownerScope.userId, records = records))
                    }
                }.bodyAsText(),
            ).results

        override suspend fun pull(ownerScope: OwnerScope.User, after: Long): ShoppingSyncPage =
            json.decodeFromString(
                send(SHOPPING_SYNC_PATH + "pull") { path ->
                    client.get(path) {
                        withToken()
                        parameter("expectedUserId", ownerScope.userId)
                        parameter("after", after)
                    }
                }.bodyAsText(),
            )
    }

    val inventoryPurchases = InventoryPurchaseSender { ownerScope, purchase ->
        send(INVENTORY_PURCHASES_PATH) { path ->
            client.post(path) {
                withToken()
                jsonBody(withExpectedUserId(json.encodeToJsonElement(purchase), ownerScope))
            }
        }
    }

    val inventory: InventoryRemote = object : InventoryRemote {
        override suspend fun fetch(ownerScope: OwnerScope.User): String =
            send(INVENTORY_ITEMS_PATH) { path ->
                client.get(path) {
                    withToken()
                    parameter("expectedUserId", ownerScope.userId)
                }
            }.bodyAsText()

        override suspend fun adjust(adjustment: InventoryAdjustment): String =
            send(INVENTORY_ADJUSTMENTS_PATH) { path ->
                client.post(path) {
                    withToken()
                    jsonBody(adjustment)
                }
            }.bodyAsText()

        override suspend fun change(change: InventoryItemChange): String =
            when (change) {
                is RenameInventoryItem -> post("items/rename", change)
                is SetInventoryItemCategory -> post("items/category", change)
                is ChangeTrackingMode -> post("items/tracking-mode", change)
                is ChangeStockUnit -> post("items/stock-unit", change)
                is UpdateInventoryLot -> post("lots/update", change)
            }

        override suspend fun delete(inventoryItemId: String) {
            post("items/delete", mapOf("inventoryItemId" to inventoryItemId))
        }

        private suspend inline fun <reified T> post(operation: String, body: T): String =
            send("$INVENTORY_PATH/$operation") { path ->
                client.post(path) {
                    withToken()
                    jsonBody(body)
                }
            }.bodyAsText()

        override suspend fun correctConsumption(correction: ConsumptionCorrection): String = post("recipe-consumptions/correct", correction)

        override suspend fun undoConsumption(undo: ConsumptionUndo): String = post("recipe-consumptions/undo", undo)

        override suspend fun stockMadeRecipe(stocking: MadeRecipeStocking) {
            post("made-recipes/stock", stocking)
        }

        override suspend fun register(ownerScope: OwnerScope.User, registration: InventoryRegistration) {
            send(INVENTORY_ITEMS_PATH) { path ->
                client.post(path) {
                    withToken()
                    jsonBody(withExpectedUserId(json.encodeToJsonElement(registration), ownerScope))
                }
            }
        }
    }

    val reports: ReportRemote = ReportRemote { target, reason, detail ->
        val (path, id) = when (target) {
            is ReportTarget.Recipe -> "recipes" to ("recipePublicId" to target.publicId)
            is ReportTarget.UserName -> "users" to ("handle" to target.handle)
        }

        postForResult("$REPORTS_PATH/$path", mapOf(id, "reason" to reason, "detail" to detail))
    }

    // 結果を { result } で返す API。
    private suspend fun postForResult(path: String, body: Map<String, String>): String {
        val response = send(path) {
            client.post(it) {
                withToken()
                jsonBody(json.encodeToJsonElement(body))
            }
        }.bodyAsText()

        return json.parseToJsonElement(response).jsonObject.getValue("result").jsonPrimitive.content
    }

    val recipes: RecipeRemote = object : RecipeRemote {
        override suspend fun fetchList(ownerScope: OwnerScope.User): String = get(RECIPES_PATH, ownerScope)

        override suspend fun fetchHouseholdSize(ownerScope: OwnerScope.User): String = get("$RECIPES_PATH/household-size", ownerScope)

        override suspend fun fetchView(ownerScope: OwnerScope.User, publicId: String): String =
            get("$RECIPES_PATH/view", ownerScope, "publicId" to publicId)

        override suspend fun fetchLinked(ownerScope: OwnerScope.User, publicIds: List<String>): String =
            post("$RECIPES_PATH/linked", ownerScope, JsonObject(mapOf("publicIds" to json.encodeToJsonElement(publicIds))))

        override suspend fun planShopping(ownerScope: OwnerScope.User, request: RecipeShoppingRequest): String =
            post("$RECIPES_PATH/shopping-plan", ownerScope, json.encodeToJsonElement(request))

        override suspend fun planCook(ownerScope: OwnerScope.User, request: RecipeCookRequest): String =
            post("$RECIPES_PATH/cook-plan", ownerScope, json.encodeToJsonElement(request))

        override suspend fun recordCook(record: RecipeCookRecord): String = post("$RECIPES_PATH/cooks", json.encodeToJsonElement(record))

        override suspend fun cancelCook(recipePublicId: String, sourceId: String): String =
            post("$RECIPES_PATH/cooks/cancel", json.encodeToJsonElement(mapOf("recipePublicId" to recipePublicId, "sourceId" to sourceId)))

        override suspend fun openDraft(ownerScope: OwnerScope.User, publicId: String): String =
            get("$RECIPES_PATH/draft", ownerScope, "publicId" to publicId)

        override suspend fun checkDraft(ownerScope: OwnerScope.User, request: RecipeDraftCheckRequest): String =
            post("$RECIPES_PATH/draft/check", ownerScope, json.encodeToJsonElement(request))

        override suspend fun saveDraft(ownerScope: OwnerScope.User, request: RecipeDraftSaveRequest): String =
            post("$RECIPES_PATH/draft/save", ownerScope, json.encodeToJsonElement(request))

        override suspend fun openForkDraft(ownerScope: OwnerScope.User, publicId: String): String =
            get("$RECIPES_PATH/draft/fork", ownerScope, "publicId" to publicId)

        override suspend fun fetchParentChanges(ownerScope: OwnerScope.User, publicId: String): String =
            get("$RECIPES_PATH/parent-changes", ownerScope, "publicId" to publicId)

        override suspend fun applyParentChanges(ownerScope: OwnerScope.User, request: ApplyParentChangesRequest): String =
            post("$RECIPES_PATH/parent-changes/apply", ownerScope, json.encodeToJsonElement(request))

        override suspend fun dismissParentChanges(ownerScope: OwnerScope.User, publicId: String, compared: String): Boolean {
            val body = post(
                "$RECIPES_PATH/parent-changes/dismiss",
                ownerScope,
                JsonObject(mapOf("publicId" to JsonPrimitive(publicId), "compared" to JsonPrimitive(compared))),
            )

            return json.parseToJsonElement(body).jsonObject.getValue("dismissed").jsonPrimitive.boolean
        }

        override suspend fun fetchPassphrase(publicId: String): String? =
            passphraseOf(send("$RECIPES_PATH/passphrase") { client.get(it) { withToken(); parameter("publicId", publicId) } }.bodyAsText())

        override suspend fun regeneratePassphrase(publicId: String): String? =
            passphraseOf(post("$RECIPES_PATH/passphrase/regenerate", publicIdBody(publicId)))

        override suspend fun delete(publicId: String) {
            post("$RECIPES_PATH/delete", publicIdBody(publicId))
        }

        private fun passphraseOf(body: String): String? = json.parseToJsonElement(body).jsonObject.string("passphrase")

        private fun publicIdBody(publicId: String) = JsonObject(mapOf("publicId" to JsonPrimitive(publicId)))

        override suspend fun searchLinkableUsers(query: String): String = getOthers("linkable-users", "query" to query)

        override suspend fun fetchUserRecipes(handle: String): String = getOthers("linkable-users/recipes", "handle" to handle)

        // ほかの人の公開しているもの。ログインの人によらない。
        private suspend fun getOthers(path: String, parameter: Pair<String, String>): String =
            send("$RECIPES_PATH/$path") {
                client.get(it) {
                    withToken()
                    parameter(parameter.first, parameter.second)
                }
            }.bodyAsText()

        override suspend fun searchPublic(query: String, tagIds: List<String>, cursor: String?): String =
            send("$RECIPES_PATH/public") {
                client.get(it) {
                    withToken()
                    parameter("query", query)
                    tagIds.forEach { id -> parameter("tags", id) }
                    parameter("cursor", cursor)
                }
            }.bodyAsText()

        override suspend fun unlock(publicId: String, passphrase: String): String =
            postForResult("$RECIPES_PATH/unlock", mapOf("publicId" to publicId, "passphrase" to passphrase))

        override suspend fun fetchCooks(ownerScope: OwnerScope.User, cursor: String?): String =
            get("$RECIPES_PATH/cooks", ownerScope, *listOfNotNull(cursor?.let { "cursor" to it }).toTypedArray())

        override suspend fun fetchMakeable(ownerScope: OwnerScope.User): String = get("$RECIPES_PATH/makeable", ownerScope)

        override suspend fun fetchCookStats(ownerScope: OwnerScope.User, publicId: String): String =
            get("$RECIPES_PATH/cooks/stats", ownerScope, "publicId" to publicId)

        override suspend fun markUnmanaged(ownerScope: OwnerScope.User, ingredientName: String) {
            val command = mapOf("kind" to "mark-unmanaged-by-name", "name" to ingredientName)

            post(INGREDIENT_DICTIONARY_PATH, ownerScope, JsonObject(mapOf("command" to json.encodeToJsonElement(command))))
        }

        private suspend fun post(path: String, ownerScope: OwnerScope.User, body: JsonElement): String =
            post(path, withExpectedUserId(body, ownerScope))

        private suspend fun post(path: String, body: JsonElement): String =
            send(path) {
                client.post(it) {
                    withToken()
                    jsonBody(body)
                }
            }.bodyAsText()

        private suspend fun get(path: String, ownerScope: OwnerScope.User, vararg query: Pair<String, String>): String =
            send(path) {
                client.get(it) {
                    withToken()
                    parameter("expectedUserId", ownerScope.userId)
                    query.forEach { (name, value) -> parameter(name, value) }
                }
            }.bodyAsText()
    }

    suspend fun signOut() {
        try {
            send(AUTH_PATH_PREFIX + "sign-out") { path -> client.post(path) { withToken() } }
        } finally {
            tokenStore.clear()
        }
    }

    suspend fun profile(): Profile =
        json.decodeFromString(
            send("/api/v1/me/profile") { path -> client.get(path) { withToken() } }.bodyAsText(),
        )

    // サーバーは、送る欄と同じ段に expectedUserId を受け取る。
    private fun withExpectedUserId(body: JsonElement, ownerScope: OwnerScope.User) =
        JsonObject(body.jsonObject + ("expectedUserId" to JsonPrimitive(ownerScope.userId)))

    private suspend fun HttpRequestBuilder.withToken() {
        tokenStore.read()?.let { bearerAuth(it) }
    }

    private inline fun <reified T> HttpRequestBuilder.jsonBody(body: T) {
        contentType(ContentType.Application.Json)
        setBody(body)
    }

    private suspend fun send(path: String, request: suspend (String) -> HttpResponse): HttpResponse {
        val response = request(path)

        response.headers[SET_AUTH_TOKEN_HEADER]?.let { tokenStore.write(it) }

        if (response.status.isSuccess()) {
            return response
        }

        if (response.status == HttpStatusCode.UpgradeRequired) {
            updateRequiredState.value = true
        }

        if (response.status == HttpStatusCode.Unauthorized && !path.startsWith(AUTH_PATH_PREFIX)) {
            tokenStore.clear()
        }

        throw toApiException(path, response.status.value, response.bodyAsText())
    }

    // API（/api/v1 と版の確認）は { error: { code, message } }、Better Auth は { code, message } を返す。
    private fun toApiException(path: String, status: Int, body: String): ApiException {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
        val apiError = root?.get("error") as? JsonObject

        if (apiError != null) {
            return ApiException(
                code = apiError.string("code"),
                status = status,
                message = apiError.string("message") ?: UNEXPECTED_RESPONSE_MESSAGE,
            )
        }

        val code = root?.string("code")
        val message = if (path.startsWith(AUTH_PATH_PREFIX)) authErrorMessage(code, status) else UNEXPECTED_RESPONSE_MESSAGE

        return ApiException(code = code, status = status, message = message)
    }

    private fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
}
