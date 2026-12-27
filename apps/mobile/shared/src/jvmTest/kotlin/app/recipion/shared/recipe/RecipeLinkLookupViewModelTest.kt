package app.recipion.shared.recipe

import androidx.room.Room
import app.recipion.shared.localdb.LocalDatabase
import app.recipion.shared.localdb.buildLocalDatabase
import app.recipion.shared.runViewModelTest
import kotlinx.coroutines.flow.first
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RecipeLinkLookupViewModelTest {
    private val database: LocalDatabase = buildLocalDatabase(Room.inMemoryDatabaseBuilder<LocalDatabase>())
    private val asked = mutableListOf<String>()
    private var isOffline = false

    @AfterTest
    fun close() = database.close()

    // 打ち終わった文字だけで人を探し、選んだ人のレシピは1回だけ取る。失敗したら、次に打ったときに聞き直す。
    @Test
    fun asksOnlyWhenNeeded() = runViewModelTest {
        val remote = object : UnusedRecipeRemote() {
            override suspend fun searchLinkableUsers(query: String): String {
                asked += query
                return """[{"handle":"taro","name":"たろう"}]"""
            }

            override suspend fun fetchUserRecipes(handle: String): String {
                asked += handle
                if (isOffline) throw IOException()
                return "[]"
            }
        }
        val viewModel = RecipeLinkLookupViewModel(RecipeRepository(database, remote)).tracked()
        val texts = recipeEditorData.messages.otherLinks

        viewModel.ask(OtherLinkQuery.Users("t"))
        viewModel.ask(OtherLinkQuery.Users("ta"))
        assertEquals(texts.searchingUsers, viewModel.state.value.notice)
        assertEquals("taro", viewModel.state.first { it.users.isNotEmpty() }.users.single().handle)

        isOffline = true
        viewModel.ask(OtherLinkQuery.Recipes("taro", ""))
        viewModel.state.first { it.notice.orEmpty().startsWith(texts.recipesFailed) }

        isOffline = false
        viewModel.ask(OtherLinkQuery.Recipes("taro", "煮"))
        viewModel.state.first { it.notice == texts.noRecipes }
        viewModel.ask(OtherLinkQuery.Recipes("taro", "煮物"))
        assertEquals(listOf("ta", "taro", "taro"), asked)

        viewModel.ask(null)
        assertNull(viewModel.state.value.notice)
    }
}
