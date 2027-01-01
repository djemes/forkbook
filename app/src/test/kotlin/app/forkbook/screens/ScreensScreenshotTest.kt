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
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import app.forkbook.core.data.recipe.DraftRecipes
import app.forkbook.core.data.recipe.GroupChoices
import app.forkbook.core.data.settings.Appearance
import app.forkbook.core.data.settings.CookingSettings
import app.forkbook.core.data.settings.NotificationSettings
import app.forkbook.core.domain.ask.AskParser
import app.forkbook.core.domain.ask.AskRanking
import app.forkbook.core.domain.cooking.CookingLines
import app.forkbook.core.domain.cooking.DockSpot
import app.forkbook.core.importer.VideoLinks
import app.forkbook.core.model.AgreementAcceptance
import app.forkbook.core.model.CuisineGroup
import app.forkbook.core.model.DraftIngredient
import app.forkbook.core.model.DraftStep
import app.forkbook.core.model.EnergyUnit
import app.forkbook.core.model.ImportJob
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.ImportProblem
import app.forkbook.core.model.ImportStatus
import app.forkbook.core.model.KitchenTimer
import app.forkbook.core.model.LibraryFilters
import app.forkbook.core.model.LibraryGrouping
import app.forkbook.core.model.LibraryLayout
import app.forkbook.core.model.LibraryQuery
import app.forkbook.core.model.NutritionFilters
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.RecipeDraft
import app.forkbook.core.model.RecipeGroups
import app.forkbook.core.model.SourcePlatform
import app.forkbook.core.model.Tag
import app.forkbook.core.model.TimerState
import app.forkbook.core.model.TypeGroup
import app.forkbook.core.model.UnitSystem
import app.forkbook.core.network.FoodApiError
import app.forkbook.ui.common.SecretText
import app.forkbook.ui.cooking.CookingActions
import app.forkbook.ui.cooking.CookingScreen
import app.forkbook.ui.cooking.CookingUiState
import app.forkbook.ui.cooking.CookingVideo
import app.forkbook.ui.cooking.CookingViewModel
import app.forkbook.ui.cooking.MoveHint
import app.forkbook.ui.cooking.RingProblem
import app.forkbook.ui.detail.ChangeGroupChoices
import app.forkbook.ui.detail.DetailActions
import app.forkbook.ui.detail.DetailUiState
import app.forkbook.ui.detail.RecipeDetailScreen
import app.forkbook.ui.editor.EditorActions
import app.forkbook.ui.editor.EditorForm
import app.forkbook.ui.editor.EditorUiState
import app.forkbook.ui.editor.RecipeEditorScreen
import app.forkbook.ui.editor.ReviewState
import app.forkbook.ui.help.HelpEntry
import app.forkbook.ui.help.HelpScreen
import app.forkbook.ui.help.HelpUiState
import app.forkbook.ui.imports.AddActions
import app.forkbook.ui.imports.AddSheetContent
import app.forkbook.ui.imports.ImportActions
import app.forkbook.ui.imports.ImportsScreen
import app.forkbook.ui.legal.AgreementScreen
import app.forkbook.ui.legal.PrivacyPolicyScreen
import app.forkbook.ui.legal.TermsScreen
import app.forkbook.ui.library.LibraryActions
import app.forkbook.ui.library.LibraryFilters
import app.forkbook.ui.library.LibraryScreen
import app.forkbook.ui.library.LibraryUiState
import app.forkbook.ui.nutrition.MatchPicker
import app.forkbook.ui.nutrition.NutritionBasis
import app.forkbook.ui.nutrition.NutritionPanel
import app.forkbook.ui.nutrition.NutritionPerServingCard
import app.forkbook.ui.nutrition.PickerActions
import app.forkbook.ui.onboarding.OnboardingScreen
import app.forkbook.ui.onboarding.OnboardingStep
import app.forkbook.ui.onboarding.OnboardingUiState
import app.forkbook.ui.settings.AboutScreen
import app.forkbook.ui.settings.AppearanceScreen
import app.forkbook.ui.settings.CookingSettingsScreen
import app.forkbook.ui.settings.FoodDatabasesActions
import app.forkbook.ui.settings.FoodDatabasesScreen
import app.forkbook.ui.settings.FoodDatabasesUiState
import app.forkbook.ui.settings.LanguageScreen
import app.forkbook.ui.settings.LicensesScreen
import app.forkbook.ui.settings.NotificationsScreen
import app.forkbook.ui.settings.SettingsActions
import app.forkbook.ui.settings.SettingsScreen
import app.forkbook.ui.settings.SupportCardState
import app.forkbook.ui.settings.UnitsScreen
import app.forkbook.ui.settings.UsdaKeyCheck
import app.forkbook.ui.theme.ForkbookTheme
import app.forkbook.ui.video.VideoSession
import app.forkbook.ui.video.VideoUi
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

    /** [waitFor]: text that loads in the background (the licenses), which waitForIdle doesn't wait for. */
    private fun capture(file: String, fontScale: Float = 1f, waitFor: String? = null, content: @Composable () -> Unit) {
        RuntimeEnvironment.setQualifiers("${size.window}-${if (night) "night" else "notnight"}-${size.density}")
        if (fontScale != 1f) RuntimeEnvironment.setFontScale(fontScale)
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { it.setContent { ForkbookTheme(darkTheme = night) { content() } } }
            compose.waitForIdle()
            if (waitFor != null) compose.waitUntil(LOAD_MS) { compose.onAllNodesWithText(waitFor, substring = true).fetchSemanticsNodes().isNotEmpty() }
            compose.onRoot().captureRoboImage("src/test/screenshots/screens/${file}.png")
        }
        if (fontScale != 1f) RuntimeEnvironment.setFontScale(1f)
    }

    private val libraryState = LibraryUiState(recipes = SampleRecipes.library, loaded = true, groupChoices = SampleRecipes.libraryGroupChoices)

    /** Group by (LIB-12): headed sections with counts, in the list and in the grid. */
    @Test fun libraryByType() = capture("${name}_library_by_type") {
        LibraryScreen(
            libraryState.copy(query = LibraryQuery(grouping = LibraryGrouping.TYPE), groups = SampleRecipes.libraryGroups),
            LibraryActions(),
            remember { SnackbarHostState() },
        )
    }

    /** Change group's body (the dialog's window isn't captured here): a cuisine picked, the type on Automatic. */
    @Test fun changeGroup() = capture("${name}_change_group") {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxSize()) {
            ChangeGroupChoices(
                RecipeGroups(CuisineGroup.INDIAN, TypeGroup.MAINS),
                cuisine = CuisineGroup.BRAZILIAN,
                type = null,
                onCuisine = {},
                onType = {},
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
            )
        }
    }

    @Test fun libraryGridByCuisine() = capture("${name}_library_grid_by_cuisine") {
        LibraryScreen(
            libraryState.copy(query = LibraryQuery(grouping = LibraryGrouping.CUISINE), groups = SampleRecipes.libraryGroups, layout = LibraryLayout.GRID),
            LibraryActions(),
            remember { SnackbarHostState() },
        )
    }

    /** The Library, with the curry open where the window shows list and detail together. */
    @Test fun library() = capture("${name}_library") {
        LibraryWithDetail(libraryState, DetailUiState(loaded = true, recipe = SampleRecipes.curry))
    }

    /** Pinned (LIB-13): the pinned recipes head the list under their own heading, the rest follow in the sort. */
    @Test fun libraryPinned() = capture("${name}_library_pinned") {
        LibraryScreen(libraryState.copy(recipes = SampleRecipes.pinnedLibrary), LibraryActions(), remember { SnackbarHostState() })
    }

    /** Pinned stays above the groups. */
    @Test fun libraryPinnedByType() = capture("${name}_library_pinned_by_type") {
        LibraryScreen(
            libraryState.copy(recipes = SampleRecipes.pinnedLibrary, query = LibraryQuery(grouping = LibraryGrouping.TYPE), groups = SampleRecipes.libraryGroups),
            LibraryActions(),
            remember { SnackbarHostState() },
        )
    }

    /** Reorder on the Pinned heading: a handle per pinned recipe, in rows whatever the layout. */
    @Test fun libraryPinnedReorder() = capture("${name}_library_pinned_reorder") {
        LibraryScreen(
            libraryState.copy(recipes = SampleRecipes.pinnedLibrary, reordering = true, layout = LibraryLayout.GRID),
            LibraryActions(),
            remember { SnackbarHostState() },
        )
    }

    /** The recipe page's pin, beside the star, while pinned. */
    @Test fun recipeDetailPinned() = capture("${name}_detail_pinned") {
        RecipeDetailScreen(DetailUiState(loaded = true, recipe = SampleRecipes.curry.copy(pinOrder = 0)), DetailActions(onBack = {}))
    }

    @Test fun libraryEmpty() = capture("${name}_library_empty") {
        LibraryScreen(LibraryUiState(loaded = true), LibraryActions(), remember { SnackbarHostState() })
    }

    @Test fun recipeDetail() = capture("${name}_detail") {
        RecipeDetailScreen(DetailUiState(loaded = true, recipe = SampleRecipes.curry), DetailActions(onBack = {}))
    }

    /** The heading hint above the ingredients (Phase 8.8). */
    @Test fun recipeDetailHeadingHint() = capture("${name}_detail_heading_hint") {
        RecipeDetailScreen(DetailUiState(loaded = true, recipe = SampleRecipes.curry, headingHint = "Toppings"), DetailActions(onBack = {}))
    }

    @Test fun editor() = capture("${name}_editor") {
        var n = 0
        val form = EditorForm.from(SampleRecipes.curry, Locale.US) { "header${n++}" }
        RecipeEditorScreen(EditorUiState(loaded = true, isNew = false, form = form), EditorActions(), remember { SnackbarHostState() })
    }

    @Test fun settings() = capture("${name}_settings") { SettingsScreen(onBack = {}, actions = SettingsActions(updates = {})) }

    @Test fun appearance() = capture("${name}_appearance") {
        AppearanceScreen(Appearance(), wallpaperColorsAvailable = true, onThemeMode = {}, onUseWallpaperColors = {}, onBack = {})
    }

    @Test fun units() = capture("${name}_units") { UnitsScreen(UnitSystem.METRIC, EnergyUnit.KCAL, {}, {}, {}) }

    @Test fun settingsWithKofiCard() = capture("${name}_settings_kofi") {
        SettingsScreen(onBack = {}, actions = SettingsActions(updates = {}), supportCard = SupportCardState(shown = true, url = ""))
    }

    @Test fun librarySelecting() = capture("${name}_library_selecting") {
        LibraryScreen(
            libraryState.copy(selection = setOf(libraryState.recipes.first().id)),
            LibraryActions(),
            remember { SnackbarHostState() },
        )
    }

    /** The Ask bar (Phase 6.1): what it understood as chips, what fits, and one recipe at a smaller serving. */
    private val askState: LibraryUiState
        get() {
            val text = "under 650 kcal, 25 g protein"
            val ranked = AskRanking.rank(AskParser.parse(text), SampleRecipes.library, emptyList())
            return libraryState.copy(query = LibraryQuery(text), recipes = ranked.recipes, ask = ranked)
        }

    @Test fun libraryAsk() = capture("${name}_library_ask") {
        LibraryWithDetail(askState, DetailUiState(loaded = true, recipe = SampleRecipes.curry))
    }

    @Test fun libraryAskLargeText() {
        if (size != ScreenSize.PHONE) return
        capture("${name}_library_ask_font200", fontScale = 2f) { LibraryScreen(askState, LibraryActions(), remember { SnackbarHostState() }) }
    }

    @Test fun language() = capture("${name}_language") { LanguageScreen(listOf("en", "pt-BR"), current = null, onBack = {}, onPick = {}) }

    @Test fun about() = capture("${name}_about") { AboutScreen(versionName = "1.0.0", versionCode = 1, donationUrl = "https://ko-fi.com/example", onBack = {}, onOpenUpdates = {}) }

    @Test fun help() = capture("${name}_help") {
        HelpScreen(HelpUiState(expanded = setOf(HelpEntry.NUTRITION_STATUS)), {}, {})
    }

    @Test fun agreement() = capture("${name}_agreement") { AgreementScreen(onAccept = {}, onDecline = {}) }

    @Test fun terms() = capture("${name}_terms") { TermsScreen(AgreementAcceptance(1, ACCEPTED_AT, "1.0.0"), {}) }

    @Test fun privacy() = capture("${name}_privacy") { PrivacyPolicyScreen({}) }

    @Test fun firstRunWelcome() = capture("${name}_first_run_welcome") { FirstRun(OnboardingStep.WELCOME) }

    @Test fun firstRunUnits() = capture("${name}_first_run_units") { FirstRun(OnboardingStep.UNITS) }

    private val detailWithNutrition = DetailUiState(loaded = true, recipe = SampleRecipes.curryMatched, nutrition = SampleRecipes.curryNutrition)

    private val filtersWithNutrition = LibraryFilters(nutrition = NutritionFilters(maxKcalPerServing = 650.0, minProteinGPerServing = 40.0, completeNutritionOnly = true))

    private val foodDatabases = FoodDatabasesUiState(usdaKey = SecretText("not-a-real-key-a1b2"))

    private val foodDatabasesNoKey = FoodDatabasesUiState(check = UsdaKeyCheck.Failed(FoodApiError.Offline()))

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
            LibraryFilters(filtersWithNutrition.copy(type = TypeGroup.MAINS), SampleRecipes.libraryGroupChoices, listOf(Tag("t1", "Weeknight")), {})
        }
    }

    @Test fun editorNutrition() = capture("${name}_editor_nutrition") {
        Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
            NutritionPerServingCard(SampleRecipes.curryResult, Modifier.padding(16.dp))
        }
    }

    @Test fun foodDatabases() = capture("${name}_food_databases") { FoodDatabasesScreen(foodDatabases, FoodDatabasesActions()) }

    /** The numbered steps, and a failed check with Save anyway. */
    @Test fun foodDatabasesNoKey() = capture("${name}_food_databases_no_key") { FoodDatabasesScreen(foodDatabasesNoKey, FoodDatabasesActions()) }

    /** NFR-7: the most-read screen at 200 % text. Phone only; the layout question is width. */
    /** The servings slider at 8 on a recipe for 4 (Phase 4.6): changed lines keep their original, and a default can be saved. */
    private fun scaledDetail(recipe: Recipe = SampleRecipes.curry) = DetailUiState(
        loaded = true,
        recipe = recipe,
        chosenServings = 8.0,
        lines = recipe.ingredients.associate { it.id to CookingLines.line(it, 2.0, UnitSystem.AS_WRITTEN, withParts = true) },
    )

    @Test fun recipeDetailScaled() = capture("${name}_detail_scaled") { RecipeDetailScreen(scaledDetail(), DetailActions(onBack = {})) }

    /** Scaled, with servings the source didn't give, at 200 % text: the slider's headline wraps beside Custom…. */
    @Test fun recipeDetailScaledLargeText() {
        if (size != ScreenSize.PHONE) return
        capture("${name}_detail_scaled_font200", fontScale = 2f) {
            RecipeDetailScreen(scaledDetail(SampleRecipes.curry.copy(servingsEstimated = true)), DetailActions(onBack = {}))
        }
    }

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
            Surface(color = MaterialTheme.colorScheme.surface) { LibraryFilters(filtersWithNutrition, GroupChoices(), emptyList(), {}) }
        }
        capture("${name}_food_databases_font200", fontScale = 2f) { FoodDatabasesScreen(foodDatabases, FoodDatabasesActions()) }
    }

    /** The screens every install passes through, and the new settings pages, at 200 % text. */
    @Test fun familyLargeText() {
        if (size != ScreenSize.PHONE) return
        capture("${name}_agreement_font200", fontScale = 2f) { AgreementScreen(onAccept = {}, onDecline = {}) }
        capture("${name}_first_run_welcome_font200", fontScale = 2f) { FirstRun(OnboardingStep.WELCOME) }
        capture("${name}_first_run_units_font200", fontScale = 2f) { FirstRun(OnboardingStep.UNITS) }
        capture("${name}_settings_font200", fontScale = 2f) { SettingsScreen(onBack = {}, actions = SettingsActions(updates = {})) }
        capture("${name}_about_font200", fontScale = 2f) { AboutScreen(versionName = "1.0.0", versionCode = 1, onBack = {}) }
        // The tabs scroll sideways at large text instead of breaking words.
        capture("${name}_licenses_font200", fontScale = 2f, waitFor = "Forkbook license") { LicensesScreen(onBack = {}) }
        capture("${name}_library_empty_font200", fontScale = 2f) {
            LibraryScreen(LibraryUiState(loaded = true), LibraryActions(), remember { SnackbarHostState() })
        }
    }

    private val cooking = CookingUiState(
        loaded = true,
        recipe = SampleRecipes.curry,
        content = CookingViewModel.build(SampleRecipes.curry, 4.0, UnitSystem.METRIC),
        servings = 4.0,
    )

    private val trayTimers = listOf(
        KitchenTimer("t1", "Simmer", durationMs = 900_000L, endsAt = 0L, state = TimerState.RINGING),
        KitchenTimer("t2", "Fry", durationMs = 480_000L, endsAt = 754_000L),
        KitchenTimer("t3", "Rest", durationMs = 600_000L, remainingMs = 305_000L, state = TimerState.PAUSED),
    )

    @Composable
    private fun Cooking(state: CookingUiState, problem: RingProblem? = null) {
        CookingScreen(state, CookingActions(), problem, fixedNow = 0L)
    }

    @Test fun cookingBeforeYouStart() = capture("${name}_cooking_before") { Cooking(cooking) }

    @Test fun cookingStep() = capture("${name}_cooking_step") { Cooking(cooking.copy(page = 3)) }

    /** Three timers, one ringing, on the step with a chip. */
    @Test fun cookingTimers() = capture("${name}_cooking_timers") { Cooking(cooking.copy(page = 1, timers = trayTimers)) }

    /** Scaled and in US units for this recipe only: every changed line keeps its original. */
    @Test fun cookingScaledUs() = capture("${name}_cooking_scaled_us") {
        Cooking(cooking.copy(units = UnitSystem.US, servings = 6.0, content = CookingViewModel.build(SampleRecipes.curry, 6.0, UnitSystem.US)))
    }

    @Test fun cookingFinish() = capture("${name}_cooking_finish") { Cooking(cooking.copy(page = 5)) }

    /** Phase 8.16: the video open on a step with timers, floating in a corner on phones, at the side pane's top on wide windows. */
    @Test fun cookingVideo() = capture("${name}_cooking_video") { CookingWithVideo() }

    @Test fun cookingVideoLargeText() {
        if (size != ScreenSize.PHONE) return
        capture("${name}_cooking_video_font200", fontScale = 2f) { CookingWithVideo() }
    }

    /** The one-time "Hold and drag to move" beside the card (owner, 2026-11-14); phones only, where the card floats. */
    @Test fun cookingVideoHint() {
        if (size != ScreenSize.PHONE) return
        capture("${name}_cooking_video_hint") { CookingWithVideo(MoveHint({ true }, {})) }
    }

    @Composable
    private fun CookingWithVideo(hint: MoveHint = MoveHint.NEVER) {
        val video = remember {
            val ui = VideoUi(VideoLinks.parse("https://youtu.be/aBcDeFgHiJk")!!, previews = false)
            CookingVideo(ui, VideoSession(), shown = true, spot = DockSpot.BOTTOM_END, hint = hint) { true }
        }
        CookingScreen(cooking.copy(page = 1, timers = trayTimers.drop(1)), CookingActions(), null, fixedNow = 0L, video = video)
    }

    @Test fun cookingRingProblem() = capture("${name}_cooking_ring_problem") { Cooking(cooking.copy(page = 1, timers = trayTimers.drop(1)), RingProblem.NOTIFICATIONS_OFF) }

    @Test fun settingsCooking() = capture("${name}_settings_cooking") { CookingSettingsScreen(CookingSettings(), {}, {}) }

    @Test fun settingsNotifications() = capture("${name}_settings_notifications") { Notifications() }

    @Composable
    private fun Notifications() = NotificationsScreen(
        NotificationSettings(permissionAsked = true, freezerEnabled = true),
        allowed = false,
        onOpenSystem = {},
        onChannel = {},
        onTimerCountdown = {},
        onImports = {},
        onBack = {},
    )

    @Test fun firstRunExtras() = capture("${name}_first_run_extras") { FirstRun(OnboardingStep.EXTRAS) }

    /** The bold element at 200 % text: everything scrolls, and no number is cut off. Phone only, the layout question is width. */
    @Test fun cookingLargeText() {
        if (size != ScreenSize.PHONE) return
        capture("${name}_cooking_before_font200", fontScale = 2f) { Cooking(cooking) }
        capture("${name}_cooking_timers_font200", fontScale = 2f) { Cooking(cooking.copy(page = 1, timers = trayTimers)) }
        capture("${name}_cooking_finish_font200", fontScale = 2f) { Cooking(cooking.copy(page = 5)) }
        capture("${name}_settings_cooking_font200", fontScale = 2f) { CookingSettingsScreen(CookingSettings(), {}, {}) }
        capture("${name}_settings_notifications_font200", fontScale = 2f) { Notifications() }
        capture("${name}_first_run_extras_font200", fontScale = 2f) { FirstRun(OnboardingStep.EXTRAS) }
    }

    private fun importJob(id: String, status: ImportStatus, problem: ImportProblem? = null, draft: RecipeDraft? = null, nextTryAt: Long? = null) =
        ImportJob(id, 0L, ImportKind.URL, "https://example.com/chicken-curry", status = status, problem = problem, draft = draft, tries = 1, nextTryAt = nextTryAt)

    private val sampleDraft = RecipeDraft(
        title = "Weeknight chicken curry",
        servings = 4.0,
        ingredients = SampleRecipes.curry.ingredients.map { DraftIngredient(it.originalText, it.groupLabel) },
        steps = SampleRecipes.curry.steps.map { DraftStep(it.text) },
        siteName = "Example Kitchen",
        sourceUrl = "https://example.com/chicken-curry",
        platform = SourcePlatform.WEB,
    )

    private val queue = listOf(
        importJob("a", ImportStatus.READY_FOR_REVIEW, draft = sampleDraft),
        importJob("b", ImportStatus.FETCHING),
        importJob("c", ImportStatus.WAITING_NETWORK),
        importJob("d", ImportStatus.NEEDS_INPUT, ImportProblem.CAPTION_HIDDEN),
    )

    @Test fun imports() = capture("${name}_imports") { ImportsScreen(queue, {}, ImportActions()) }

    /** What the user can do when an import stops. */
    @Test fun importsProblems() = capture("${name}_imports_problems") {
        ImportsScreen(
            listOf(importJob("a", ImportStatus.FAILED, ImportProblem.REFUSED), importJob("b", ImportStatus.NEEDS_INPUT, ImportProblem.POST_HAS_NO_RECIPE)),
            {},
            ImportActions(),
        )
    }

    @Test fun addSheet() = capture("${name}_add_sheet") {
        Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) { AddSheetContent(3, AddActions()) }
    }

    @Test fun review() = capture("${name}_review") {
        var n = 0
        val draft = sampleDraft.copy(servings = null)
        val recipe = DraftRecipes.toRecipe(draft) { it }
        val form = EditorForm.from(recipe, Locale.US) { "row${n++}" }.copy(servings = "")
        RecipeEditorScreen(
            EditorUiState(loaded = true, isNew = true, form = form, review = ReviewState.of("j", draft, duplicateId = "r")),
            EditorActions(),
            remember { SnackbarHostState() },
        )
    }

    /** Recipe format 2 (Phase 8.17): review lists what the JSON got wrong and the lines the rules couldn't split. */
    @Test fun reviewFormatProblems() = capture("${name}_review_format") {
        var n = 0
        val draft = sampleDraft.copy(
            ingredients = sampleDraft.ingredients +
                app.forkbook.core.model.DraftIngredient("1 glug olive oil", parts = app.forkbook.core.model.IngredientParts(quantity = 1.0, name = "olive oil")) +
                app.forkbook.core.model.DraftIngredient("2 x"),
            formatProblems = listOf(
                app.forkbook.core.model.FormatProblem(app.forkbook.core.model.FormatProblemKind.UNIT, "1 glug olive oil", "glug"),
                app.forkbook.core.model.FormatProblem(app.forkbook.core.model.FormatProblemKind.AISLE, "1 lemon", "fruit_stand"),
            ),
        )
        val recipe = DraftRecipes.toRecipe(draft) { it }
        val form = EditorForm.from(recipe, Locale.US) { "row${n++}" }
        RecipeEditorScreen(
            EditorUiState(loaded = true, isNew = true, form = form, review = ReviewState.of("j", draft, duplicateId = null)),
            EditorActions(),
            remember { SnackbarHostState() },
        )
    }

    @Test fun importsLargeText() {
        if (size != ScreenSize.PHONE) return
        capture("${name}_imports_font200", fontScale = 2f) { ImportsScreen(queue, {}, ImportActions()) }
        capture("${name}_add_sheet_font200", fontScale = 2f) {
            Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) { AddSheetContent(3, AddActions()) }
        }
    }

    @Composable
    private fun FirstRun(step: OnboardingStep) {
        OnboardingScreen(OnboardingUiState(step, UnitSystem.METRIC), onNext = {}, onBack = {}, onUnits = {}, onFinish = {})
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
        /** Noon UTC, so the date reads the same in any time zone. */
        private const val ACCEPTED_AT = 1793448000000L
        private const val LOAD_MS = 5_000L

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}, night={1}")
        fun params(): List<Array<Any>> =
            ScreenSize.entries.flatMap { listOf(arrayOf<Any>(it, false), arrayOf<Any>(it, true)) }
    }
}
