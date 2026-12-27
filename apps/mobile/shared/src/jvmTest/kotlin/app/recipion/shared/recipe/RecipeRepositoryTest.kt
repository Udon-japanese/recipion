package app.recipion.shared.recipe

import androidx.room.Room
import app.recipion.shared.api.ApiException
import app.recipion.shared.api.Loaded
import app.recipion.shared.config.RECIPE_VIEW_EXAMPLE_JSON
import app.recipion.shared.localdb.LocalDatabase
import app.recipion.shared.localdb.buildLocalDatabase
import app.recipion.shared.runViewModelTest
import app.recipion.shared.shopping.OwnerScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private const val T = "2026-12-27T00:00:00.000Z"
private val user = OwnerScope.User("u1")

private fun listBody(vararg ids: String, tag: String = "晩ご飯") = ids.joinToString(",", "[", "]") {
    """{"publicId":"$it","name":"$it","yieldText":"2人分","visibility":"private","cover":null,"publicTags":[],"personalTags":["$tag"],"createdAt":"$T"}"""
}

class RecipeRepositoryTest {
    private val database: LocalDatabase = buildLocalDatabase(Room.inMemoryDatabaseBuilder<LocalDatabase>())
    private var respondList: () -> String = { listBody("r1") }
    private var respondView: () -> String = { RECIPE_VIEW_EXAMPLE_JSON }
    private var respondLinked: (List<String>) -> String = { "{}" }
    private var respondPublic: suspend (String, List<String>, String?) -> String = { _, _, _ -> error("使わない") }
    private var respondDelete: () -> Unit = {}
    private val triedPassphrases = mutableListOf<String>()
    private var respondMakeable: () -> String = { "[]" }
    private var respondCooks: (String?) -> String = { error("使わない") }
    private var respondHouseholdSize: () -> String = { """{"householdSize":null}""" }
    private val repository = RecipeRepository(
        database,
        object : UnusedRecipeRemote() {
            override suspend fun searchPublic(query: String, tagIds: List<String>, cursor: String?) = respondPublic(query, tagIds, cursor)

            override suspend fun delete(publicId: String) = respondDelete()

            override suspend fun unlock(publicId: String, passphrase: String): String {
                triedPassphrases += passphrase
                return if (passphrase == "ねこりんご") "unlocked" else "wrong"
            }

            override suspend fun fetchMakeable(ownerScope: OwnerScope.User) = respondMakeable()

            override suspend fun fetchCooks(ownerScope: OwnerScope.User, cursor: String?) = respondCooks(cursor)

            override suspend fun fetchList(ownerScope: OwnerScope.User) = respondList()

            override suspend fun fetchHouseholdSize(ownerScope: OwnerScope.User) = respondHouseholdSize()

            override suspend fun fetchView(ownerScope: OwnerScope.User, publicId: String) = respondView()

            override suspend fun fetchLinked(ownerScope: OwnerScope.User, publicIds: List<String>) = respondLinked(publicIds)
        },
    )

    @AfterTest
    fun close() = database.close()

    // 通信できないときは、開いたことのある自分のレシピを控えから出す。ログインの問題のときは出さない。
    @Test
    fun fallsBackToCache() = runTest {
        respondView = { throw IOException() }
        assertFailsWith<IOException> { repository.loadRecipe(user, "r1") }

        respondView = { RECIPE_VIEW_EXAMPLE_JSON }
        val view = repository.loadRecipe(user, "r1", now = T).value
        val recipes = repository.loadList(user, now = T).value

        respondView = { throw IOException() }
        respondList = { throw IOException() }
        assertEquals(Loaded(view, cachedAt = T, isOffline = true), repository.loadRecipe(user, "r1"))
        assertEquals(Loaded(recipes, cachedAt = T, isOffline = true), repository.loadList(user))
        assertFailsWith<IOException> { repository.loadRecipe(OwnerScope.User("u2"), "r1") }

        respondView = { throw ApiException("AUTH_REQUIRED", 401, "ログインしてください") }
        assertFailsWith<ApiException> { repository.loadRecipe(user, "r1") }

        repository.clear(user)
        assertNull(repository.cachedRecipe(user, "r1"))
        assertNull(repository.cachedList(user))
    }

    // 他の人のレシピ・見られなくなったレシピ・一覧から消えたレシピは、端末に残さない。
    @Test
    fun keepsOnlyOwnExistingRecipes() = runTest {
        data class Case(val label: String, val change: suspend () -> Unit)

        listOf(
            Case("他の人の") {
                respondView = { RECIPE_VIEW_EXAMPLE_JSON.replace(Regex("\"isOwn\":\\s*true"), "\"isOwn\":false") }
                repository.loadRecipe(user, "r1")
            },
            Case("見られない") {
                respondView = { "null" }
                assertNull(repository.loadRecipe(user, "r1").value)
            },
            Case("一覧にない") {
                respondList = { listBody("r2") }
                repository.loadList(user)
            },
        ).forEach { case ->
            respondView = { RECIPE_VIEW_EXAMPLE_JSON }
            repository.loadRecipe(user, "r1")
            assertNotNull(repository.cachedRecipe(user, "r1"), case.label)

            case.change()

            assertNull(repository.cachedRecipe(user, "r1"), case.label)
        }
        assertNotNull(repository.cachedList(user))
    }

    // リンク先の材料は、読めなければ、開いたことのある自分のレシピから出す。
    @Test
    fun loadsLinkedRecipes() = runTest {
        val example = checkNotNull(repository.loadRecipe(user, "r1").value).recipe
        val recipe = example.copy(ingredients = listOf(RecipeIngredient("l", "[[ルウ]]", null)))
        val body = Json.parseToJsonElement(RECIPE_VIEW_EXAMPLE_JSON).jsonObject.getValue("recipe")

        respondLinked = { ids -> """{"${ids.single()}":$body}""" }
        assertEquals(mapOf("r2" to example), repository.loadLinkedRecipes(user, recipe))
        assertEquals(emptyMap(), repository.loadLinkedRecipes(user, example))

        respondLinked = { throw IOException() }
        assertEquals(emptyMap(), repository.loadLinkedRecipes(user, recipe))
        repository.loadRecipe(user, "r2")
        assertEquals(mapOf("r2" to example), repository.loadLinkedRecipes(user, recipe))

        respondLinked = { throw ApiException("AUTH_REQUIRED", 401, "ログインしてください") }
        assertFailsWith<ApiException> { repository.loadLinkedRecipes(user, recipe) }
    }

    // うちの人数の量で見せ、「元に戻す」はレシピの量にする。人数を読めなくても、レシピは出す。
    @Test
    fun showsRecipeForHousehold() = runViewModelTest {
        suspend fun open(): RecipeDetailViewModel = RecipeDetailViewModel(user, "r1", repository).tracked().also { viewModel ->
            viewModel.refresh()
            viewModel.state.first { !it.isLoading && it.view != null }
        }
        fun RecipeDetailViewModel.shown() = state.value.yieldControl?.current

        respondHouseholdSize = { throw ApiException("INTERNAL", 500, "失敗") }
        assertEquals(4.0, open().shown())

        respondHouseholdSize = { """{"householdSize":3}""" }
        val viewModel = open()
        assertEquals(3.0, viewModel.shown())

        viewModel.typeYield("1/2")
        assertEquals(0.5, viewModel.shown())
        viewModel.typeYield("0")
        assertEquals(0.5, viewModel.shown())
        viewModel.resetYield()
        assertEquals(4.0, viewModel.shown())

        // 通信できないときも、控えた人数で見せる。一覧を読み直しても、控えは残る。
        repository.loadList(user)
        respondHouseholdSize = { throw IOException() }
        respondView = { throw IOException() }
        assertEquals(3.0, open().shown())
    }

    // 読み直してなくなったタグは、絞り込みから外す（一覧が空のままにならない）。
    @Test
    fun dropsUnusedTagFilter() = runViewModelTest {
        val viewModel = RecipeListViewModel(user, repository).tracked()
        suspend fun refresh(): RecipeListUiState {
            viewModel.refresh()
            return viewModel.state.first { !it.isLoading && it.recipes != null }
        }

        refresh()
        viewModel.toggleTag(RecipeTagFilter.Personal("晩ご飯"))
        assertEquals(1, viewModel.state.value.shown.size)

        respondList = { listBody("r1", tag = "ランチ") }
        val state = refresh()

        assertEquals(emptySet(), state.selectedTags)
        assertEquals(1, state.shown.size)
    }

    // 「在庫で作れる」：比べ終わるまでと、比べられないときは、作れるか分からないレシピを見せない。
    @Test
    fun showsOnlyMakeable() = runViewModelTest {
        respondList = { listBody("r1", "r2") }
        respondMakeable = { throw IOException() }

        val viewModel = RecipeListViewModel(user, repository).tracked()
        viewModel.refresh()
        viewModel.state.first { it.recipes != null && !it.isLoading }
        viewModel.setMakeableOnly(true)
        assertEquals(emptyList(), viewModel.state.value.shown)

        respondMakeable = { """[{"publicId":"r2","label":"冷凍で代用"}]""" }
        viewModel.refresh()

        val shown = viewModel.state.first { it.shown.isNotEmpty() }.shown
        assertEquals(listOf("r2" to "冷凍で代用"), shown.map { it.publicId to viewModel.state.value.makeableLabel(it) })

        viewModel.setMakeableOnly(false)
        assertEquals(2, viewModel.state.value.shown.size)
    }

    // つくった記録：続きを読んだあとに読み直しても、続きの分は残り、消えた記録は消え、増えた記録は上に出る。
    @Test
    fun keepsLoadedCooks() = runViewModelTest {
        fun page(vararg ids: String, next: String?) = ids.joinToString(",", """{"entries":[""", """],"nextCursor":${next?.let { "\"$it\"" }}}""") {
            """{"id":"$it","cookedAt":"$T","recipeName":"$it","publicId":null,"yieldText":"2人分","author":null}"""
        }

        respondCooks = { cursor -> if (cursor == null) page("d", "c", next = "c1") else page("c", "b", next = "c2") }

        val viewModel = RecipeCookLogViewModel(user, repository).tracked()
        suspend fun ids() = viewModel.state.first { !it.isLoading }.entries?.map { it.id }

        viewModel.refresh()
        assertEquals(listOf("d", "c"), ids())
        viewModel.loadMore()
        assertEquals(listOf("d", "c", "b"), ids())

        respondCooks = { cursor -> if (cursor == null) page("e", "c", next = "c1") else page("a", next = null).also { assertEquals("c2", cursor) } }
        viewModel.refresh()
        assertEquals(listOf("e", "c", "b"), ids())
        viewModel.loadMore()
        assertEquals(listOf("e", "c", "b", "a"), ids())
        assertEquals(false, viewModel.state.value.hasMore)
    }

    // 消せたら控えも消す。消せなかったら、控えは残して理由を出す。
    @Test
    fun deletesRecipe() = runViewModelTest {
        repository.loadRecipe(user, "r1")
        respondDelete = { throw IOException() }

        val viewModel = RecipeOwnerViewModel(user, "r1", repository).tracked()

        viewModel.delete()
        assertEquals(false, viewModel.state.first { it.errorMessage != null }.isDeleted)
        assertNotNull(repository.cachedRecipe(user, "r1"))

        viewModel.state.first { !it.isWorking }
        respondDelete = {}
        viewModel.delete()
        assertNull(viewModel.state.first { it.isDeleted }.errorMessage)
        assertNull(repository.cachedRecipe(user, "r1"))
    }

    // 見つからないレシピ：リンクのパスフレーズは1回だけ自分から試し、開けたら読み直す。
    @Test
    fun unlocksSharedRecipe() = runViewModelTest {
        respondView = { if ("ねこりんご" in triedPassphrases) RECIPE_VIEW_EXAMPLE_JSON else "null" }

        val viewModel = RecipeDetailViewModel(user, "r1", repository, sharedPassphrase = "ちがう").tracked()

        repeat(2) {
            viewModel.refresh()
            viewModel.state.first { it.isMissing && !it.isLoading && !it.unlock.isWorking }
        }
        assertEquals(listOf("ちがう"), triedPassphrases)
        assertNotNull(viewModel.state.value.unlock.errorMessage)

        viewModel.typePassphrase("ねこりんご")
        viewModel.unlock()
        assertEquals(false, viewModel.state.first { it.view != null }.isMissing)
    }

    // みんなのレシピ：続きは足し、条件を変えたら入れ替える。前の検索の結果が遅れて届いても、混ざらない。
    @Test
    fun searchesPublicRecipes() = runViewModelTest {
        fun page(vararg ids: String, next: String?) = ids.joinToString(",", """{"recipes":[""", """],"nextCursor":${next?.let { "\"$it\"" }}}""") {
            """{"publicId":"$it","name":"$it","yieldText":"","publicTags":["new_tag"],"ingredientPreview":{"names":["卵"],"total":3},"authorName":"a","authorHandle":"a"}"""
        }
        val slow = CompletableDeferred<Unit>()

        respondPublic = { query, tags, cursor ->
            when {
                query == "遅い" -> page("slow", next = null).also { slow.await() }
                tags.isNotEmpty() -> page("tagged-${tags.single()}", next = null)
                cursor == null -> page("a", "b", next = "c1")
                else -> page("b", "c", next = null)
            }
        }

        val viewModel = PublicRecipesViewModel(repository).tracked()
        suspend fun ids() = viewModel.state.first { !it.isLoading }.recipes?.map { it.publicId }

        viewModel.start()
        assertEquals(listOf("a", "b"), ids())
        viewModel.loadMore()
        assertEquals(listOf("a", "b", "c"), ids())
        assertEquals("卵 ほか2品" to emptyList(), viewModel.state.value.recipes?.first()?.run { ingredientPreview.label() to tagLabels() })

        // 読み終えた一覧の更新に失敗しても、やり直せる。
        val respond = respondPublic
        respondPublic = { _, _, _ -> error("失敗") }
        viewModel.reload()
        assertEquals(listOf("a", "b", "c"), ids())
        respondPublic = respond
        viewModel.retry()
        assertEquals(listOf("a", "b"), ids())

        viewModel.type("遅い")
        viewModel.submit()
        assertNull(viewModel.state.value.recipes)
        viewModel.type("")
        viewModel.submit()
        slow.complete(Unit)
        assertEquals(listOf("a", "b"), ids())

        val tag = publicTagCategories.first().tags.first()
        viewModel.chooseTags(setOf(tag))
        assertEquals(listOf("tagged-${tag.id}"), ids())
    }
}
