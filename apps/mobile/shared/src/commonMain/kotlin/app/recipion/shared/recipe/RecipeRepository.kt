package app.recipion.shared.recipe

import app.recipion.shared.api.Loaded
import app.recipion.shared.api.loadOrCached
import app.recipion.shared.api.gen.PublicRecipePage
import app.recipion.shared.api.gen.RecipeCookPage
import app.recipion.shared.api.gen.RecipeCookPlan
import app.recipion.shared.api.gen.RecipeCookStats
import app.recipion.shared.api.gen.RecipeShoppingChoice
import app.recipion.shared.api.gen.RecipeShoppingPlan
import app.recipion.shared.config.recipeData
import app.recipion.shared.localdb.DeviceSettingRow
import app.recipion.shared.localdb.LocalDatabase
import app.recipion.shared.localdb.RecipeCacheRow
import app.recipion.shared.shopping.OwnerScope
import app.recipion.shared.shopping.isoTimestampNow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

// ログインが ownerScope の人でなければ、サーバーが断る。戻り値は、応答の JSON。
interface RecipeRemote {
    // GET /api/v1/recipes
    suspend fun fetchList(ownerScope: OwnerScope.User): String

    // GET /api/v1/recipes/household-size
    suspend fun fetchHouseholdSize(ownerScope: OwnerScope.User): String

    // GET /api/v1/recipes/view（見つからない・見られないときは null）
    suspend fun fetchView(ownerScope: OwnerScope.User, publicId: String): String

    // POST /api/v1/recipes/linked（リンク先の中のリンクも、たどって返る）
    suspend fun fetchLinked(ownerScope: OwnerScope.User, publicIds: List<String>): String

    // POST /api/v1/recipes/shopping-plan
    suspend fun planShopping(ownerScope: OwnerScope.User, request: RecipeShoppingRequest): String

    // POST /api/v1/recipes/cook-plan
    suspend fun planCook(ownerScope: OwnerScope.User, request: RecipeCookRequest): String

    // POST /api/v1/recipes/cooks（つくった回数が返る）
    suspend fun recordCook(record: RecipeCookRecord): String

    // POST /api/v1/recipes/cooks/cancel（同じ）
    suspend fun cancelCook(recipePublicId: String, sourceId: String): String

    // GET /api/v1/recipes/draft（なければ null）
    suspend fun openDraft(ownerScope: OwnerScope.User, publicId: String): String

    // POST /api/v1/recipes/draft/check
    suspend fun checkDraft(ownerScope: OwnerScope.User, request: RecipeDraftCheckRequest): String

    // GET /api/v1/recipes/draft/fork（もとにできなければ null）
    suspend fun openForkDraft(ownerScope: OwnerScope.User, publicId: String): String

    // GET /api/v1/recipes/parent-changes（なければ null）
    suspend fun fetchParentChanges(ownerScope: OwnerScope.User, publicId: String): String

    // POST /api/v1/recipes/parent-changes/apply（比べたあとで変わっていたら null）
    suspend fun applyParentChanges(ownerScope: OwnerScope.User, request: ApplyParentChangesRequest): String

    // POST /api/v1/recipes/parent-changes/dismiss の dismissed
    suspend fun dismissParentChanges(ownerScope: OwnerScope.User, publicId: String, compared: String): Boolean

    // POST /api/v1/recipes/draft/save
    suspend fun saveDraft(ownerScope: OwnerScope.User, request: RecipeDraftSaveRequest): String

    // GET /api/v1/recipes/passphrase（限定公開でなければ null）
    suspend fun fetchPassphrase(publicId: String): String?

    // POST /api/v1/recipes/passphrase/regenerate
    suspend fun regeneratePassphrase(publicId: String): String?

    // POST /api/v1/recipes/delete
    suspend fun delete(publicId: String)

    // GET /api/v1/recipes/public
    suspend fun searchPublic(query: String, tagIds: List<String>, cursor: String?): String

    // GET /api/v1/recipes/linkable-users
    suspend fun searchLinkableUsers(query: String): String

    // GET /api/v1/recipes/linkable-users/recipes
    suspend fun fetchUserRecipes(handle: String): String

    // POST /api/v1/recipes/unlock の result（unlocked・wrong・locked）
    suspend fun unlock(publicId: String, passphrase: String): String

    // GET /api/v1/recipes/cooks（cursor は、続きを取るとき）
    suspend fun fetchCooks(ownerScope: OwnerScope.User, cursor: String?): String

    // GET /api/v1/recipes/makeable
    suspend fun fetchMakeable(ownerScope: OwnerScope.User): String

    // GET /api/v1/recipes/cooks/stats
    suspend fun fetchCookStats(ownerScope: OwnerScope.User, publicId: String): String

    // POST /api/v1/ingredients/dictionary（在庫で管理しない食材にする）
    suspend fun markUnmanaged(ownerScope: OwnerScope.User, ingredientName: String)
}

// 一覧と、うちの人数の控えの行。
private const val LIST_ID = ""
private const val HOUSEHOLD_SIZE_ID = "household-size"

// 書きかけの行。後ろに draftName が付く。
private const val DRAFT_ID_PREFIX = "draft:"

private const val KEEPS_SCREEN_ON_KEY = "recipe.keepsScreenOn"
private const val SHOPPING_AMOUNT_MODE_KEY = "recipe.shoppingAmountMode"

// レシピを読む。一覧と、開いた自分のレシピを端末に控え、読めなければ控えを使う。
class RecipeRepository(database: LocalDatabase, private val remote: RecipeRemote) {
    private val dao = database.recipeCache()
    private val settingsDao = database.deviceSettings()

    // ログアウトで消したあとに、読み込み中だったものを書かない。
    private val mutex = Mutex()

    suspend fun cachedList(ownerScope: OwnerScope.User): Loaded<List<RecipeSummary>>? =
        cached(ownerScope, LIST_ID, ::decodeRecipeSummaries)

    suspend fun cachedRecipe(ownerScope: OwnerScope.User, publicId: String): Loaded<RecipeView?>? =
        cached(ownerScope, publicId, ::decodeRecipeView)

    private suspend fun <T> cached(ownerScope: OwnerScope.User, id: String, decode: (String) -> T): Loaded<T>? {
        val row = dao.cache(ownerScope.key, id) ?: return null

        return try {
            Loaded(decode(row.payload), cachedAt = row.cachedAt)
        } catch (_: SerializationException) {
            // アプリの更新で、控えの形が合わなくなった。
            null
        }
    }

    suspend fun loadList(ownerScope: OwnerScope.User, now: String = isoTimestampNow()): Loaded<List<RecipeSummary>> =
        mutex.withLock {
            loadOrCached(cached = { cachedList(ownerScope) }) {
                val body = remote.fetchList(ownerScope)
                val recipes = decodeRecipeSummaries(body)

                dao.putCache(RecipeCacheRow(ownerScope.key, LIST_ID, cachedAt = now, payload = body))
                // ほかの端末で消したレシピの控えも消す。
                val keptIds = recipes.mapTo(mutableSetOf(LIST_ID, HOUSEHOLD_SIZE_ID)) { it.publicId }
                dao.cachedIds(ownerScope.key).filterNot { it in keptIds || it.startsWith(DRAFT_ID_PREFIX) }.forEach { dao.deleteCache(ownerScope.key, it) }

                recipes
            }
        }

    // value が null なのは、見つからない・見られないとき。
    suspend fun loadRecipe(
        ownerScope: OwnerScope.User,
        publicId: String,
        now: String = isoTimestampNow(),
    ): Loaded<RecipeView?> = mutex.withLock {
        loadOrCached(cached = { cachedRecipe(ownerScope, publicId) }) {
            val body = remote.fetchView(ownerScope, publicId)
            val view = decodeRecipeView(body)

            // 他の人のレシピは、非公開になったあとも読めてしまうので、控えない。
            if (view?.isOwn == true) {
                dao.putCache(RecipeCacheRow(ownerScope.key, publicId, cachedAt = now, payload = body))
            } else {
                dao.deleteCache(ownerScope.key, publicId)
            }

            view
        }
    }

    // 材料のリンク先のレシピ（公開 ID → レシピ）。他の人のレシピも混ざるので、控えない。
    // 読めなければ、開いたことのある自分のレシピの控えから集める。
    suspend fun loadLinkedRecipes(ownerScope: OwnerScope.User, recipe: Recipe): Map<String, Recipe> {
        val ids = recipe.linkedIngredientIds().ifEmpty { return emptyMap() }

        return loadOrCached(cached = { Loaded(cachedLinkedRecipes(ownerScope, recipe)) }) {
            decodeLinkedRecipes(remote.fetchLinked(ownerScope, ids))
        }.value
    }

    suspend fun cachedLinkedRecipes(ownerScope: OwnerScope.User, recipe: Recipe): Map<String, Recipe> = buildMap {
        val waiting = ArrayDeque(recipe.linkedIngredientIds())
        val seen = mutableSetOf(recipe.publicId)

        while (waiting.isNotEmpty() && size < recipeData.linkedRecipe.maxTargets) {
            val id = waiting.removeFirst()
            val linked = if (seen.add(id)) cachedRecipe(ownerScope, id)?.value?.recipe else null

            if (linked != null) {
                put(id, linked)
                waiting += linked.linkedIngredientIds()
            }
        }
    }

    // うちの人数（設定していなければ null）。
    suspend fun householdSize(ownerScope: OwnerScope.User, now: String = isoTimestampNow()): Loaded<Double?> = mutex.withLock {
        loadOrCached(cached = { cachedHouseholdSize(ownerScope) }) {
            val body = remote.fetchHouseholdSize(ownerScope)

            decodeHouseholdSize(body).also { dao.putCache(RecipeCacheRow(ownerScope.key, HOUSEHOLD_SIZE_ID, cachedAt = now, payload = body)) }
        }
    }

    suspend fun cachedHouseholdSize(ownerScope: OwnerScope.User): Loaded<Double?>? =
        cached(ownerScope, HOUSEHOLD_SIZE_ID, ::decodeHouseholdSize)

    // レシピを見ているあいだ、画面を消さないか（この端末の設定。初めは、消さない）。
    suspend fun keepsScreenOn(): Boolean = settingsDao.value(KEEPS_SCREEN_ON_KEY)?.toBooleanStrictOrNull() ?: true

    suspend fun rememberKeepsScreenOn(keepsOn: Boolean) = settingsDao.put(DeviceSettingRow(KEEPS_SCREEN_ON_KEY, "$keepsOn"))

    // 材料を在庫と比べて、買い物メモに入れるものを決める。今の在庫で決めるので、控えない。
    internal suspend fun planShopping(ownerScope: OwnerScope.User, request: RecipeShoppingRequest): RecipeShoppingPlan =
        decodeRecipeShoppingPlan(remote.planShopping(ownerScope, request))

    // 「つくった！」で、在庫から引くものを決める。
    internal suspend fun planCook(ownerScope: OwnerScope.User, request: RecipeCookRequest): RecipeCookPlan =
        decodeRecipeCookPlan(remote.planCook(ownerScope, request))

    // 同じ印で送り直しても、記録は1回だけ。
    internal suspend fun recordCook(record: RecipeCookRecord): RecipeCookStats? = decodeRecipeCookStats(remote.recordCook(record))

    internal suspend fun cancelCook(recipePublicId: String, sourceId: String): RecipeCookStats? =
        decodeRecipeCookStats(remote.cancelCook(recipePublicId, sourceId))

    internal suspend fun searchPublic(search: PublicRecipeSearch, cursor: String?): PublicRecipePage =
        decodePublicRecipePage(remote.searchPublic(search.query, search.tags.map { it.id }, cursor))

    // 全体公開のレシピがある、ほかの人。
    internal suspend fun linkableUsers(query: String): List<LinkableUser> = decodeLinkableUsers(remote.searchLinkableUsers(query))

    internal suspend fun userRecipes(handle: String): List<OtherRecipeTarget> = decodeOtherRecipes(remote.fetchUserRecipes(handle))

    // 自分の限定公開のレシピの、パスフレーズ。端末には控えない。
    internal suspend fun passphrase(publicId: String): String? = remote.fetchPassphrase(publicId)

    internal suspend fun regeneratePassphrase(publicId: String): String? = remote.regeneratePassphrase(publicId)

    internal suspend fun deleteRecipe(ownerScope: OwnerScope.User, publicId: String) = mutex.withLock {
        remote.delete(publicId)
        dao.deleteCache(ownerScope.key, publicId)
        RecipeEditorKind.entries.forEach { discardDraft(ownerScope, draftName(it, publicId)) }
    }

    // 端末に残した書きかけ。
    internal suspend fun keptDraft(ownerScope: OwnerScope.User, name: String): StoredRecipeDraft? =
        cached(ownerScope, DRAFT_ID_PREFIX + name) { Json.decodeFromString<StoredRecipeDraft>(it) }?.value

    internal suspend fun keepDraft(ownerScope: OwnerScope.User, name: String, draft: StoredRecipeDraft, now: String = isoTimestampNow()) =
        dao.putCache(RecipeCacheRow(ownerScope.key, DRAFT_ID_PREFIX + name, cachedAt = now, payload = Json.encodeToString(draft)))

    internal suspend fun discardDraft(ownerScope: OwnerScope.User, name: String) = dao.deleteCache(ownerScope.key, DRAFT_ID_PREFIX + name)

    internal suspend fun openDraft(ownerScope: OwnerScope.User, publicId: String): RecipeDraft? =
        Json.decodeFromString(remote.openDraft(ownerScope, publicId))

    internal suspend fun openForkDraft(ownerScope: OwnerScope.User, parentPublicId: String, newPublicId: String): RecipeDraft? =
        Json.decodeFromString<RecipeDraft?>(remote.openForkDraft(ownerScope, parentPublicId))?.copy(publicId = newPublicId)

    internal suspend fun parentChanges(ownerScope: OwnerScope.User, publicId: String): ParentChanges? =
        Json.decodeFromString(remote.fetchParentChanges(ownerScope, publicId))

    // 取り込んだ結果の下書きを、端末に残す。戻り値は、できたか（比べたあとで変わっていたら false）。
    internal suspend fun applyParentChanges(ownerScope: OwnerScope.User, request: ApplyParentChangesRequest): Boolean {
        val draft = Json.decodeFromString<RecipeDraft?>(remote.applyParentChanges(ownerScope, request)) ?: return false

        keepDraft(
            ownerScope,
            draftName(RecipeEditorKind.Merge, request.publicId),
            StoredRecipeDraft(draft, savedVisibility = draft.visibility, isYieldTouched = true),
        )

        return true
    }

    // 戻り値は、取り込まないことにしたか（比べたあとで変わっていたら false）。
    internal suspend fun dismissParentChanges(ownerScope: OwnerScope.User, publicId: String, compared: String): Boolean =
        remote.dismissParentChanges(ownerScope, publicId, compared)

    internal suspend fun checkDraft(ownerScope: OwnerScope.User, draft: RecipeDraft, edit: RecipeDraftEdit?): CheckedRecipeDraft =
        decodeCheckedRecipeDraft(remote.checkDraft(ownerScope, RecipeDraftCheckRequest(draft, edit)))

    internal suspend fun saveDraft(ownerScope: OwnerScope.User, draft: RecipeDraft, overwrite: Boolean): RecipeDraftSaveResult =
        Json.decodeFromString<RecipeDraftSaveResponse>(remote.saveDraft(ownerScope, RecipeDraftSaveRequest(draft, overwrite))).result

    // 限定公開のレシピを、パスフレーズで開ける。戻り値は、サーバーの結果。
    internal suspend fun unlock(publicId: String, passphrase: String): String = remote.unlock(publicId, passphrase)

    internal suspend fun cooks(ownerScope: OwnerScope.User, cursor: String? = null): RecipeCookPage =
        decodeRecipeCookPage(remote.fetchCooks(ownerScope, cursor))

    // 在庫で作れる自分のレシピ（公開 ID → 行に付ける印）。今の在庫で決めるので、控えない。
    internal suspend fun makeableRecipes(ownerScope: OwnerScope.User): Map<String, String?> =
        decodeMakeableRecipes(remote.fetchMakeable(ownerScope))

    internal suspend fun cookStats(ownerScope: OwnerScope.User, publicId: String): RecipeCookStats? =
        decodeRecipeCookStats(remote.fetchCookStats(ownerScope, publicId))

    internal suspend fun markUnmanaged(ownerScope: OwnerScope.User, ingredientName: String) = remote.markUnmanaged(ownerScope, ingredientName)

    // 買い物メモに入れる量の決め方（この端末の設定。初めは、いつもの量）。
    suspend fun shoppingAmountMode(): RecipeShoppingChoice.AmountMode {
        val saved = settingsDao.value(SHOPPING_AMOUNT_MODE_KEY)

        return RecipeShoppingChoice.AmountMode.entries.find { it.value == saved } ?: RecipeShoppingChoice.AmountMode.USUAL
    }

    suspend fun rememberShoppingAmountMode(mode: RecipeShoppingChoice.AmountMode) =
        settingsDao.put(DeviceSettingRow(SHOPPING_AMOUNT_MODE_KEY, mode.value))

    suspend fun clear(ownerScope: OwnerScope.User) = mutex.withLock { dao.deleteCaches(ownerScope.key) }
}
