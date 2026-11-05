package app.forkbook.ui.library

import android.content.Context
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.NoAi
import app.forkbook.R
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.imports.CookbookFiles
import app.forkbook.core.data.imports.ImportIntake
import app.forkbook.core.data.imports.ImportNotifications
import app.forkbook.core.data.imports.ImportRepository
import app.forkbook.core.data.notify.Notifier
import app.forkbook.core.data.recipe.LibraryRepository
import app.forkbook.core.data.recipe.RecipeGroupsRepository
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.Step
import app.forkbook.testing.TestRepositories
import app.forkbook.ui.theme.ForkbookTheme
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The Ask bar's happy path (Phase 6.1, DSC-1, DSC-2): type a request, see what it understood and what fits, with no AI. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-port-xxhdpi")
class AskBarTest {
    @get:Rule val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: ForkbookDatabase
    private lateinit var viewModel: LibraryViewModel

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, ForkbookDatabase::class.java).allowMainThreadQueries().build()
        val repos = TestRepositories(context, db)
        val notifications = ImportNotifications(context, Notifier(context), repos.settings)
        val imports = ImportRepository(db, {}, { true }, notifications, NoAi, CookbookFiles(context)) { 1_000L }
        val intake = ImportIntake(db, {}, { true }, NoAi, CookbookFiles(context)) { 1_000L }
        runBlocking {
            add(repos, "teriyaki", "Chicken teriyaki bowl", "Japanese", "chicken thighs", 548.0, 42.0)
            add(repos, "pad", "Pad thai", "Thai", "chicken breast", 820.0, 38.0)
            add(repos, "stew", "Beef stew", "French", "beef", 600.0, 35.0)
        }
        viewModel = LibraryViewModel(LibraryRepository(db, RecipeGroupsRepository(db)), repos.recipes, imports, intake, SavedStateHandle(), repos.settings, repos.shopping)
    }

    @Suppress("LongParameterList")
    private suspend fun add(repos: TestRepositories, id: String, title: String, cuisine: String, ingredient: String, kcal: Double, protein: Double) {
        repos.recipes.save(Recipe(id = id, title = title, cuisine = cuisine, ingredients = listOf(Ingredient("$id-i", ingredient)), steps = listOf(Step("$id-s", "Cook."))))
        db.nutritionDao().setSummary(id, kcal, protein, NutritionStatus.CALCULATED)
    }

    @After fun tearDown() = db.close()

    @Test fun aRequestShowsWhatItUnderstoodAndWhatFits() {
        compose.setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            ForkbookTheme {
                LibraryScreen(
                    state,
                    LibraryActions(onText = viewModel::setText),
                    remember { SnackbarHostState() },
                )
            }
        }
        compose.onNodeWithText("Ask for a recipe…").performTextInput("650 kcal, chicken, Asian")

        compose.waitUntil(TIMEOUT_MS) { compose.onAllNodesWithText("What fits in 650 kcal").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Chicken teriyaki bowl").assertIsDisplayed()
        compose.onNodeWithText("548 kcal · 42 g protein").assertIsDisplayed()
        compose.onNodeWithText("Pad thai").assertIsDisplayed()
        compose.onNodeWithText("Fits at ¾ serving").assertIsDisplayed()
        compose.onNodeWithText("Beef stew").assertDoesNotExist()

        // The calorie chip's × takes "650 kcal" out of the request.
        compose.onNodeWithContentDescription("Remove “≤ 650 kcal”").performClick()
        compose.waitUntil(TIMEOUT_MS) { compose.onAllNodesWithText("Fits at ¾ serving").fetchSemanticsNodes().isEmpty() }
        assertThat(viewModel.state.value.query.text).isEqualTo("chicken, Asian")
        compose.onNodeWithText("820 kcal · 38 g protein").assertIsDisplayed()
        compose.onNodeWithContentDescription("Remove “Asian”").assertIsDisplayed()
    }

    /** Nothing matches every word: what matches some is still shown, under "Partly matching" (Phase 8.9). */
    @Test fun withNoFullMatchTheRestIsMarkedPartly() {
        compose.setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            ForkbookTheme {
                LibraryScreen(state, LibraryActions(onText = viewModel::setText), remember { SnackbarHostState() })
            }
        }
        compose.onNodeWithText("Ask for a recipe…").performTextInput("japanese dessert")
        compose.waitUntil(TIMEOUT_MS) { compose.onAllNodesWithText(context.getString(R.string.ask_partly)).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Chicken teriyaki bowl").assertIsDisplayed()
    }

    private companion object {
        const val TIMEOUT_MS = 5_000L
    }
}
