package app.forkbook.ui.detail

import android.content.Context
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import app.forkbook.R
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.settings.DevicePrefs
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.Recipe
import app.forkbook.testing.TestRepositories
import app.forkbook.ui.theme.ForkbookTheme
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The heading hint on a recipe page (Phase 8.8): Make it a group, or Keep, which this phone remembers. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class HeadingHintTest {
    @get:Rule val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: ForkbookDatabase
    private lateinit var repos: TestRepositories
    private val prefs by lazy { DevicePrefs(context) }

    private val recipe = Recipe(
        id = "r",
        title = "Pasta",
        servings = 2.0,
        ingredients = listOf(Ingredient("a", "200 g pasta"), Ingredient("b", "Toppings"), Ingredient("c", "50 g parmesan"), Ingredient("d", "Basil")),
    )

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        db = Room.inMemoryDatabaseBuilder(context, ForkbookDatabase::class.java).build()
        repos = TestRepositories(context, db)
        prefs.update { it.copy(keptHeadings = emptySet()) }
    }

    @After fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    @Test fun makeItAGroupTurnsTheLineIntoOne() = runTest {
        repos.recipes.save(recipe)
        val hints = HeadingHintViewModel("r", repos.recipes, prefs)
        hints.hint.test {
            while (awaitItem()?.id != "b") Unit
            hints.makeGroup()
            while (awaitItem() != null) Unit
        }
        val saved = repos.recipes.get("r")!!
        assertThat(saved.ingredients.map { it.originalText }).containsExactly("200 g pasta", "50 g parmesan", "Basil").inOrder()
        assertThat(saved.ingredients.map { it.groupLabel }).containsExactly(null, "Toppings", "Toppings").inOrder()
    }

    @Test fun keepLeavesTheLineAndTheHintGoes() = runTest {
        repos.recipes.save(recipe)
        val hints = HeadingHintViewModel("r", repos.recipes, prefs)
        hints.hint.test {
            while (awaitItem()?.id != "b") Unit
            hints.keep()
            assertThat(awaitItem()).isNull()
        }
        assertThat(repos.recipes.get("r")!!.ingredients.map { it.originalText }).contains("Toppings")
        assertThat(prefs.state.value.keptHeadings).containsExactly("r/b")
    }

    @Test fun thePageAsksAndAnswers() {
        var made = 0
        var kept = 0
        compose.setContent {
            ForkbookTheme {
                RecipeDetailScreen(
                    DetailUiState(loaded = true, recipe = recipe, headingHint = "Toppings"),
                    DetailActions(onMakeGroup = { made++ }, onKeepHeading = { kept++ }),
                )
            }
        }
        compose.onNodeWithText(context.getString(R.string.heading_hint, "Toppings")).performScrollTo().assertExists()
        compose.onNodeWithText(context.getString(R.string.heading_hint_make)).performScrollTo().performClick()
        compose.onNodeWithText(context.getString(R.string.heading_hint_keep)).performScrollTo().performClick()
        assertThat(made).isEqualTo(1)
        assertThat(kept).isEqualTo(1)
    }
}
