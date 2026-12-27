package app.recipion.shared.recipe

import androidx.room.Room
import app.recipion.shared.config.RECIPE_DRAFT_EXAMPLE_JSON
import app.recipion.shared.localdb.LocalDatabase
import app.recipion.shared.localdb.buildLocalDatabase
import app.recipion.shared.runViewModelTest
import app.recipion.shared.shopping.OwnerScope
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private val user = OwnerScope.User("u1")
private val example = Json.parseToJsonElement(RECIPE_DRAFT_EXAMPLE_JSON).jsonObject

class RecipeEditorViewModelTest {
    private val database: LocalDatabase = buildLocalDatabase(Room.inMemoryDatabaseBuilder<LocalDatabase>())
    private var problem: String? = null
    private var respondSave: (RecipeDraftSaveRequest) -> String = { "saved" }
    private val checks = mutableListOf<RecipeDraftCheckRequest>()
    private val saves = mutableListOf<RecipeDraftSaveRequest>()
    private val repository = RecipeRepository(
        database,
        object : UnusedRecipeRemote() {
            override suspend fun openDraft(ownerScope: OwnerScope.User, publicId: String) = example.getValue("draft").toString()

            override suspend fun checkDraft(ownerScope: OwnerScope.User, request: RecipeDraftCheckRequest): String {
                checks += request
                return JsonObject(example.getValue("checked").jsonObject + ("problem" to JsonPrimitive(problem))).toString()
            }

            override suspend fun saveDraft(ownerScope: OwnerScope.User, request: RecipeDraftSaveRequest): String {
                saves += request
                return respondSave(request)
            }
        },
    )

    @AfterTest
    fun close() = database.close()

    // サーバーの下書きを、欠けなく読んで送り返せる。
    @Test
    fun keepsServerDraftIntact() {
        val draft = example.getValue("draft")

        assertEquals(draft, Json.encodeToJsonElement(RecipeDraft.serializer(), Json.decodeFromJsonElement(RecipeDraft.serializer(), draft)))
    }

    // 新しいレシピ：書きかけは、アプリを終えても残る。保存に失敗して送り直しても、同じ公開 ID を使う。保存したら、書きかけは消える。
    @Test
    fun resumesAndSavesNewRecipe() = runViewModelTest {
        val first = RecipeEditorViewModel(user, null, repository).tracked()

        first.start()
        first.state.first { it.draft != null }
        first.edit { it.copy(name = "照り焼き") }
        while (repository.keptDraft(user, null) == null) kotlinx.coroutines.delay(100)

        val viewModel = RecipeEditorViewModel(user, null, repository).tracked()

        viewModel.start()
        val resumed = viewModel.state.first { it.draft != null }
        assertEquals(true to "照り焼き", resumed.isResumed to resumed.draft?.name)

        respondSave = { throw IOException() }
        viewModel.save()
        assertNotNull(viewModel.state.first { it.errorMessage != null && !it.isWorking })
        // 量を自分で入れていないので、見出しの「材料（3人分）」から入る。
        assertEquals("3人分", viewModel.state.value.draft?.yieldText)

        respondSave = { "saved" }
        viewModel.save()
        assertEquals(resumed.draft?.publicId, viewModel.state.first { it.savedPublicId != null }.savedPublicId)
        assertEquals(1, saves.map { it.draft.publicId }.toSet().size)
        assertNull(repository.keptDraft(user, null))
        assertNotEquals(createRecipePublicId(), createRecipePublicId())
    }

    // 保存できない理由があれば送らない。非公開から公開するときと、先に保存されていたときは、聞いてから保存する。
    @Test
    fun asksBeforeSaving() = runViewModelTest {
        val viewModel = RecipeEditorViewModel(user, "r1", repository).tracked()
        suspend fun settled() = viewModel.state.first { !it.isWorking }

        viewModel.start()
        viewModel.state.first { it.draft != null }

        problem = "だめ"
        viewModel.save()
        assertEquals("だめ", settled().errorMessage)
        problem = null

        viewModel.edit { it.copy(visibility = RecipeVisibility.Public) }
        viewModel.save()
        assertEquals(RecipeSaveConfirmation.Publish, settled().confirmation)
        assertEquals(0, saves.size)

        respondSave = { if (it.overwrite) "saved" else "changed-elsewhere" }
        // 画面は、確認を閉じてから保存する。
        viewModel.cancelSave()
        viewModel.confirmSave(RecipeSaveConfirmation.Publish)
        assertEquals(RecipeSaveConfirmation.Overwrite, settled().confirmation)
        viewModel.cancelSave()
        viewModel.confirmSave(RecipeSaveConfirmation.Overwrite)
        assertNotNull(viewModel.state.first { it.savedPublicId != null })
        assertEquals(listOf(false, true), saves.map { it.overwrite })
        // できあがりの量は、保存済みのまま。
        assertEquals("2人分", saves.last().draft.yieldText)
    }
}
