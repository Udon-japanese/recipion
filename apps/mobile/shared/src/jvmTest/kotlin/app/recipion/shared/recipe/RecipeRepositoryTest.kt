package app.recipion.shared.recipe

import androidx.room.Room
import app.recipion.shared.api.ApiException
import app.recipion.shared.api.Loaded
import app.recipion.shared.config.RECIPE_VIEW_EXAMPLE_JSON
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
    private val repository = RecipeRepository(
        database,
        object : RecipeRemote {
            override suspend fun fetchList(ownerScope: OwnerScope.User) = respondList()

            override suspend fun fetchView(ownerScope: OwnerScope.User, publicId: String) = respondView()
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

    // 読み直してなくなったタグは、絞り込みから外す（一覧が空のままにならない）。
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun dropsUnusedTagFilter() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))

        try {
            val viewModel = RecipeListViewModel(user, repository)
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
        } finally {
            Dispatchers.resetMain()
        }
    }
}
