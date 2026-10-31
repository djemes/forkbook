package app.forkbook.screens

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.layout.ThreePaneScaffoldDestinationItem
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import app.forkbook.core.data.settings.AppSettings
import app.forkbook.core.model.LibraryFilters
import app.forkbook.core.model.NutritionFilters
import app.forkbook.core.model.Tag
import app.forkbook.navigation.ForkbookNavShell
import app.forkbook.navigation.TopDestination
import app.forkbook.ui.detail.DetailActions
import app.forkbook.ui.detail.DetailUiState
import app.forkbook.ui.detail.RecipeDetailScreen
import app.forkbook.ui.editor.EditorForm
import app.forkbook.ui.editor.EditorActions
import app.forkbook.ui.editor.EditorUiState
import app.forkbook.ui.editor.RecipeEditorScreen
import app.forkbook.ui.library.LibraryActions
import app.forkbook.ui.library.LibraryFilters
import app.forkbook.ui.library.LibraryScreen
import app.forkbook.ui.library.LibraryUiState
import app.forkbook.ui.nutrition.MatchPicker
import app.forkbook.ui.nutrition.NutritionBasis
import app.forkbook.ui.nutrition.NutritionPanel
import app.forkbook.ui.nutrition.NutritionPerServingCard
import app.forkbook.ui.nutrition.PickerActions
import app.forkbook.ui.settings.FoodDatabasesActions
import app.forkbook.ui.settings.FoodDatabasesScreen
import app.forkbook.ui.settings.FoodDatabasesUiState
import app.forkbook.ui.settings.KeyTest
import app.forkbook.ui.settings.SettingsActions
import app.forkbook.ui.settings.SettingsScreen
import app.forkbook.ui.theme.ForkbookTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

/**
 * Library, nutrition and settings screens, on every size CLAUDE.md rule 10 names, light and dark. The screens
 * get fixed sample state, so no database or Hilt is involved. Record with `recordRoborazziDebug`, on purpose.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class ScreensScreenshotTest(private val size: ScreenSize, private val night: Boolean) {

    enum class ScreenSize(val window: String, val density: String) {
        PHONE("w411dp-h891dp-port", "xxhdpi"),
        NARROW_PHONE("w360dp-h780dp-port", "xxhdpi"),
        TABLET_PORTRAIT("w800dp-h1280dp-port", "xhdpi"),
        TABLET_LANDSCAPE("w1280dp-h800dp-land", "xhdpi"),
    }

    @get:Rule val compose = createEmptyComposeRule()

    private val theme get() = if (night) "dark" else "light"
    private val name get() = "${size.name.lowercase()}_$theme"

    private fun capture(file: String, fontScale: Float = 1f, content: @Composable () -> Unit) {
        RuntimeEnvironment.setQualifiers("${size.window}-${if (night) "night" else "notnight"}-${size.density}")
        if (fontScale != 1f) RuntimeEnvironment.setFontScale(fontScale)
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { it.setContent { ForkbookTheme(darkTheme = night) { content() } } }
            compose.waitForIdle()
            compose.onRoot().captureRoboImage("src/test/screenshots/screens/${file}.png")
        }
        if (fontScale != 1f) RuntimeEnvironment.setFontScale(1f)
    }

    private val libraryState = LibraryUiState(recipes = SampleRecipes.library, loaded = true, cuisines = listOf("Greek", "Indian"))

    /** The Library tab, with the curry open where the window shows list and detail together. */
    @Test fun library() = capture("${name}_library") {
        ForkbookNavShell(TopDestination.LIBRARY) {
            LibraryWithDetail(libraryState, DetailUiState(loaded = true, recipe = SampleRecipes.curry))
        }
    }

    @Test fun libraryEmpty() = capture("${name}_library_empty") {
        ForkbookNavShell(TopDestination.LIBRARY) {
            LibraryScreen(LibraryUiState(loaded = true), LibraryActions(), remember { SnackbarHostState() })
        }
    }

    @Test fun recipeDetail() = capture("${name}_detail") {
        RecipeDetailScreen(DetailUiState(loaded = true, recipe = SampleRecipes.curry), DetailActions(onBack = {}))
    }

    @Test fun editor() = capture("${name}_editor") {
        var n = 0
        val form = EditorForm.from(SampleRecipes.curry, Locale.US) { "header${n++}" }
        RecipeEditorScreen(EditorUiState(loaded = true, isNew = false, form = form), EditorActions(), remember { SnackbarHostState() })
    }

    @Test fun settings() = capture("${name}_settings") {
        ForkbookNavShell(TopDestination.SETTINGS) {
            SettingsScreen(AppSettings(), versionName = "1.0.0", actions = SettingsActions(), dynamicColorAvailable = true)
        }
    }

    private val detailWithNutrition = DetailUiState(loaded = true, recipe = SampleRecipes.curryMatched, nutrition = SampleRecipes.curryNutrition)

    private val filtersWithNutrition = LibraryFilters(nutrition = NutritionFilters(maxKcalPerServing = 650.0, minProteinGPerServing = 40.0, completeNutritionOnly = true))

    private val foodDatabases = FoodDatabasesUiState(usdaKeyEnding = "a1b2", usdaTest = KeyTest.REJECTED)

    /** Header summary, match lines, and the panel beside the steps where there's room. */
    @Test fun recipeDetailNutrition() = capture("${name}_detail_nutrition") {
        RecipeDetailScreen(detailWithNutrition, DetailActions(onBack = {}))
    }

    /** On phones the panel is below the fold of the detail screen, so it gets its own capture. */
    @Test fun nutritionPanel() = capture("${name}_nutrition_panel") { Panel() }

    @Test fun matchPicker() = capture("${name}_match_picker") {
        Surface(color = MaterialTheme.colorScheme.surface) { MatchPicker(SampleRecipes.picker, PickerActions()) }
    }

    @Test fun libraryFilters() = capture("${name}_library_filters") {
        Surface(color = MaterialTheme.colorScheme.surface) {
            LibraryFilters(filtersWithNutrition, listOf("Greek", "Indian"), listOf(Tag("t1", "Weeknight")), {})
        }
    }

    @Test fun editorNutrition() = capture("${name}_editor_nutrition") {
        Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
            NutritionPerServingCard(SampleRecipes.curryResult, Modifier.padding(16.dp))
        }
    }

    @Test fun foodDatabases() = capture("${name}_food_databases") { FoodDatabasesScreen(foodDatabases, FoodDatabasesActions()) }

    /** NFR-7: the most-read screen at 200 % text. Phone only; the layout question is width. */
    @Test fun recipeDetailLargeText() {
        if (size != ScreenSize.PHONE) return
        capture("${name}_detail_font200", fontScale = 2f) {
            RecipeDetailScreen(DetailUiState(loaded = true, recipe = SampleRecipes.curry), DetailActions(onBack = {}))
        }
    }

    /** The nutrition screens at 200 % text, phone only for the same reason. */
    @Test fun nutritionLargeText() {
        if (size != ScreenSize.PHONE) return
        capture("${name}_detail_nutrition_font200", fontScale = 2f) { RecipeDetailScreen(detailWithNutrition, DetailActions(onBack = {})) }
        capture("${name}_nutrition_panel_font200", fontScale = 2f) { Panel() }
        capture("${name}_match_picker_font200", fontScale = 2f) {
            Surface(color = MaterialTheme.colorScheme.surface) { MatchPicker(SampleRecipes.picker, PickerActions()) }
        }
        capture("${name}_library_filters_font200", fontScale = 2f) {
            Surface(color = MaterialTheme.colorScheme.surface) { LibraryFilters(filtersWithNutrition, emptyList(), emptyList(), {}) }
        }
        capture("${name}_food_databases_font200", fontScale = 2f) { FoodDatabasesScreen(foodDatabases, FoodDatabasesActions()) }
    }

    @Composable
    private fun Panel() {
        Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
            NutritionPanel(SampleRecipes.curryNutrition, NutritionBasis.SERVING, {}, {}, Modifier.verticalScroll(rememberScrollState()).padding(16.dp))
        }
    }

    @OptIn(ExperimentalMaterial3AdaptiveApi::class)
    @Composable
    private fun LibraryWithDetail(library: LibraryUiState, detail: DetailUiState) {
        val navigator = rememberListDetailPaneScaffoldNavigator(
            initialDestinationHistory = listOf(
                ThreePaneScaffoldDestinationItem(ListDetailPaneScaffoldRole.List),
                ThreePaneScaffoldDestinationItem(ListDetailPaneScaffoldRole.Detail, detail.recipe!!.id),
            ),
        )
        val twoPane = navigator.scaffoldDirective.maxHorizontalPartitions > 1
        if (!twoPane) {
            LibraryScreen(library, LibraryActions(), remember { SnackbarHostState() })
            return
        }
        ListDetailPaneScaffold(
            directive = navigator.scaffoldDirective,
            value = navigator.scaffoldValue,
            listPane = { AnimatedPane { LibraryScreen(library, LibraryActions(), remember { SnackbarHostState() }, selectedId = detail.recipe!!.id) } },
            detailPane = { AnimatedPane { RecipeDetailScreen(detail, DetailActions()) } },
        )
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}, night={1}")
        fun params(): List<Array<Any>> =
            ScreenSize.entries.flatMap { listOf(arrayOf<Any>(it, false), arrayOf<Any>(it, true)) }
    }
}
