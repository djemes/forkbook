package app.forkbook.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import app.forkbook.Distribution
import app.forkbook.core.data.notify.OpenExtra
import app.forkbook.ui.ai.AiProfileEditRoute
import app.forkbook.ui.ai.AiProfileEditViewModel
import app.forkbook.ui.ai.AiSettingsRoute
import app.forkbook.ui.ai.AiSetupRoute
import app.forkbook.ui.ask.WriteRecipeRoute
import app.forkbook.ui.backup.BackupRoute
import app.forkbook.ui.cooking.CookingRoute
import app.forkbook.ui.editor.PdfCoverNav
import app.forkbook.ui.editor.RecipeEditorRoute
import app.forkbook.ui.pdfpicture.PdfPictureRoute
import app.forkbook.ui.help.HelpEntry
import app.forkbook.ui.help.HelpRoute
import app.forkbook.ui.help.LocalHelp
import app.forkbook.ui.imports.CookbookChecklistRoute
import app.forkbook.ui.imports.ImportsRoute
import app.forkbook.ui.imports.ReviewResult
import app.forkbook.ui.legal.PrivacyPolicyScreen
import app.forkbook.ui.legal.TermsRoute
import app.forkbook.ui.library.HomeNav
import app.forkbook.ui.library.LibraryRoute
import app.forkbook.ui.library.showsTwoPanes
import app.forkbook.ui.onboarding.OnboardingRoute
import app.forkbook.ui.photos.CookbookPhotosRoute
import app.forkbook.ui.recipefile.RecipeFileNav
import app.forkbook.core.data.imports.AddedRecipes
import app.forkbook.ui.recipefile.RecipeFileRoute
import app.forkbook.ui.plan.MealPlanningRoute
import app.forkbook.ui.plan.PlanNav
import app.forkbook.ui.plan.PlanRoute
import app.forkbook.ui.settings.AboutRoute
import app.forkbook.ui.settings.AppearanceRoute
import app.forkbook.ui.settings.CookingSettingsRoute
import app.forkbook.ui.settings.PantryStaplesRoute
import app.forkbook.ui.settings.ImportSettingsRoute
import app.forkbook.ui.settings.FoodDatabasesRoute
import app.forkbook.ui.settings.LanguageRoute
import app.forkbook.ui.settings.LicensesScreen
import app.forkbook.ui.settings.MealTargetsRoute
import app.forkbook.ui.settings.NotificationsRoute
import app.forkbook.ui.settings.SettingsActions
import app.forkbook.ui.settings.SettingsRoute
import app.forkbook.ui.settings.UnitsRoute
import app.forkbook.ui.settings.UpdatesRoute
import app.forkbook.ui.shopping.ShoppingRoute
import app.forkbook.ui.theme.Motion
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable

@Serializable data object OnboardingDestination
@Serializable data object LibraryDestination

/** One recipe as a page of its own, on phones. From 840 dp wide it opens beside the list instead, unless it's [overPlan]. */
@Serializable data class RecipeDestination(val id: String, val overPlan: Boolean = false)

/** Edit [recipeId], write a new recipe (both null), or review the import [importJob] (IMP-9). */
@Serializable data class RecipeEditDestination(val recipeId: String? = null, val importJob: String? = null)
@Serializable data object ImportsDestination

/** A recipe file's checklist (IMP-14): [name] is the copy `RecipeFileIntake` kept. */
@Serializable data class RecipeFileDestination(val name: String)

/** "Write it with AI" (DSC-4), Forkcast's Describe: [text] is what the Ask bar held. */
@Serializable data class WriteRecipeDestination(val text: String? = null)

/** Review's From the PDF (Phase 8.11): the pictures of the PDF kept as [source], from its [page]. */
@Serializable data class PdfPictureDestination(val source: String, val page: Int)

/** A cookbook's checklist (IMP-8). */
@Serializable data class CookbookDestination(val jobId: String)

/** Cookbook page photos: the camera, then the cookbook's name (IMP-8). */
@Serializable data object CookbookPhotosDestination

/**
 * Cooking mode, opened at [step] when a timer's notification leads back to it. [servings] is what the recipe page
 * showed, as text (a plain number, "2.5"), because route arguments take no Double; null opens at the recipe's default.
 */
@Serializable data class CookingDestination(val recipeId: String, val step: Int? = null, val servings: String? = null)
@Serializable data object ShoppingDestination

/** The meal plan (PLAN-3), and Settings › Meal planning. */
@Serializable data object PlanDestination
@Serializable data object MealPlanningDestination
@Serializable data object SettingsDestination
@Serializable data object UnitsDestination
@Serializable data object CookingSettingsDestination

/** Settings › Cooking › Pantry staples (Phase 8.17), also from the shopping list's "Probably have". */
@Serializable data object PantryStaplesDestination
@Serializable data object ImportSettingsDestination
@Serializable data object MealTargetsDestination
@Serializable data object NotificationsDestination
@Serializable data object FoodDatabasesDestination
@Serializable data object BackupDestination
@Serializable data object AiSettingsDestination
@Serializable data object AiSetupDestination

/** Edit [profileId], or add a service (null). [preset] "openai" = start on OpenAI-compatible (the setup guide's Advanced). */
@Serializable data class AiProfileEditDestination(val profileId: String? = null, val preset: String? = null)
@Serializable data object AppearanceDestination
@Serializable data object LanguageDestination
@Serializable data object AboutDestination
@Serializable data object UpdatesDestination
@Serializable data object TermsDestination
@Serializable data object PrivacyPolicyDestination
@Serializable data object LicensesDestination

/** Settings › Help, opened at [entry] (a [HelpEntry] name) when an error links to it. */
@Serializable data class HelpDestination(val entry: String? = null)

/** What a notification or a launcher shortcut asks to open (`OpenExtra`). */
internal sealed interface OpenRequest {
    data class Cooking(val recipeId: String, val step: Int?) : OpenRequest

    /** Forkcast's tap on "estimated": the item itself, not the list it's in. */
    data class Review(val jobId: String) : OpenRequest

    /** A recipe file another app opened or shared with Forkbook (IMP-14): its checklist. */
    data class RecipeFile(val name: String) : OpenRequest

    data object Imports : OpenRequest

    /** A rejected key stopped an import: the fix is there, as in Forkcast. */
    data object AiSettings : OpenRequest

    /** A backup problem: Backup & data, where it's fixed, as in Forkcast. */
    data object Backup : OpenRequest

    /** "Forkbook X is available": Settings › Updates, as in Forkcast. */
    data object Updates : OpenRequest

    /** The week's plan, from its launcher shortcut. */
    data object Plan : OpenRequest

    /** Over the Library, which opens the link dialog or the search field. */
    data class Shortcut(val name: String) : OpenRequest

    companion object {
        /** Requests that open one page, by their [OpenExtra] value. */
        private val PAGES = mapOf(
            OpenExtra.IMPORTS to Imports,
            OpenExtra.AI_SETTINGS to AiSettings,
            OpenExtra.BACKUP to Backup,
            OpenExtra.UPDATES to Updates,
            OpenExtra.PLAN to Plan,
        )

        fun parse(open: String?): OpenRequest? {
            val parts = open?.split(':') ?: return null
            return when {
                parts.size == 3 && parts[0] == "cook" -> Cooking(parts[1], parts[2].toIntOrNull())
                parts.size == 2 && parts[0] == "review" -> Review(parts[1])
                parts.size == 2 && parts[0] == "recipe-file" -> RecipeFile(parts[1])
                parts.size == 2 && parts[0] == "import" -> Imports
                open in PAGES -> PAGES.getValue(open)
                open == OpenExtra.ADD_LINK || open == OpenExtra.SEARCH -> Shortcut(open)
                else -> null
            }
        }
    }
}

/** Key on the Library's back-stack entry: a recipe to open (the editor just saved it, or the window just got wide). */
internal const val OPEN_RECIPE = "open_recipe"

/** Key on the Library's back-stack entry: a recipe to delete, with Undo there. */
private const val DELETE_RECIPE = "delete_recipe"

/** The AI service the editor asked Settings › AI services to delete, with Undo there (as in Forkcast). */
private const val DELETE_AI_PROFILE = "delete_ai_profile"

/** Key on the Library's back-stack entry: a launcher shortcut for it to act on. */
private const val SHORTCUT = "shortcut"

/**
 * Key on the Library's or Imports' back-stack entry: what a checklist's Add brought in, for its snackbar and Undo
 * ([app.forkbook.core.data.imports.AddedRecipes.encode]).
 */
private const val ADDED_FROM_FILE = "added_from_file"

/** Key on the Imports back-stack entry: review saved its recipe. */
private const val REVIEW_SAVED = "review_saved"

/** Key on the Imports back-stack entry: an import to discard, with Undo there. */
private const val DISCARD_IMPORT = "discard_import"

/** A cover chosen from a PDF (Phase 8.11), handed back to the review that asked: its stored path. */
private const val PDF_COVER = "pdf_cover"

/**
 * The whole app, Forkcast's model: one home, and everything else a full page with a back arrow (NAV-1).
 * [home] is the Library and [settings] the Settings page; a test passes its own, so the rest of the graph runs without Hilt.
 */
@Composable
fun ForkbookNavHost(
    startWithOnboarding: Boolean,
    navController: NavHostController = rememberNavController(),
    openRequest: String? = null,
    onOpenHandled: () -> Unit = {},
    settings: @Composable (SettingsActions, () -> Unit) -> Unit = { actions, onBack -> SettingsRoute(onBack, actions) },
    home: @Composable (HomeNav) -> Unit = { LibraryRoute(it) },
    /** The shopping list, with Back and its way to Pantry staples. */
    shopping: @Composable (() -> Unit, () -> Unit) -> Unit = { onBack, onPantry -> ShoppingRoute(onBack = onBack, onPantry = onPantry) },
) {
    val back: () -> Unit = { navController.popBackStack() }
    val twoPanes = showsTwoPanes()

    // A notification or a shortcut: back to that recipe's cooking mode, unless it's already open, to a review, or to Imports.
    LaunchedEffect(openRequest) {
        val open = OpenRequest.parse(openRequest) ?: return@LaunchedEffect
        onOpenHandled()
        // Only once the Library exists: not during first run.
        val library = runCatching { navController.getBackStackEntry<LibraryDestination>() }.getOrNull() ?: return@LaunchedEffect
        val current = navController.currentBackStackEntry
        when (open) {
            is OpenRequest.Cooking -> {
                val cooking = current?.takeIf { it.destination.hasRoute<CookingDestination>() }?.toRoute<CookingDestination>()
                if (cooking?.recipeId != open.recipeId) navController.navigate(CookingDestination(open.recipeId, open.step))
            }
            // Imports stays underneath, so review ends where it always does.
            is OpenRequest.Review -> {
                navController.navigate(ImportsDestination) { launchSingleTop = true }
                navController.navigate(RecipeEditDestination(importJob = open.jobId))
            }
            is OpenRequest.RecipeFile -> navController.navigate(RecipeFileDestination(open.name))
            OpenRequest.Imports -> navController.navigate(ImportsDestination) { launchSingleTop = true }
            OpenRequest.AiSettings -> navController.navigate(AiSettingsDestination) { launchSingleTop = true }
            OpenRequest.Backup -> navController.navigate(BackupDestination) { launchSingleTop = true }
            OpenRequest.Plan -> navController.navigate(PlanDestination) { launchSingleTop = true }
            OpenRequest.Updates -> if (Distribution.current.hasUpdater) navController.navigate(UpdatesDestination) { launchSingleTop = true }
            is OpenRequest.Shortcut -> {
                navController.popBackStack<LibraryDestination>(inclusive = false)
                library.savedStateHandle[SHORTCUT] = open.name
            }
        }
    }

    // Forward: Material shared axis X (planning/DESIGN.md §15), the new screen slides 30 dp in from the right
    // as the old one fades. Back (button, arrow or swipe): the page slides away to the right and the
    // one underneath slides in from a little to the left. With predictive back the same slide follows
    // the finger, so a swipe previews the page below (replaces Navigation's default 70 % zoom-out).
    val axis = with(LocalDensity.current) { Motion.SHARED_AXIS.roundToPx() }
    // Every error's "Help" opens its entry, from any screen.
    val openHelp: (HelpEntry) -> Unit = { navController.navigate(HelpDestination(it.name)) { launchSingleTop = true } }
    CompositionLocalProvider(LocalHelp provides openHelp) {
        NavHost(
            navController = navController,
            startDestination = if (startWithOnboarding) OnboardingDestination else LibraryDestination,
            enterTransition = {
                slideInHorizontally(Motion.enter(Motion.LONG)) { axis } +
                    fadeIn(Motion.enter(Motion.LONG - Motion.SHARED_AXIS_FADE_OUT, delay = Motion.SHARED_AXIS_FADE_OUT))
            },
            exitTransition = { slideOutHorizontally(Motion.exit(Motion.LONG)) { -axis } + fadeOut(Motion.exit(Motion.SHARED_AXIS_FADE_OUT)) },
            popEnterTransition = { backUnder(follow = false) },
            popExitTransition = { backAway(follow = false) },
            predictivePopEnterTransition = { _ -> backUnder(follow = true) },
            predictivePopExitTransition = { _ -> backAway(follow = true) },
        ) {
            composable<OnboardingDestination> {
                OnboardingRoute(
                    onSetUpAi = { navController.navigate(AiSetupDestination) },
                    onBackup = { navController.navigate(BackupDestination) },
                    onFinished = {
                        navController.navigate(LibraryDestination) {
                            popUpTo(OnboardingDestination) { inclusive = true }
                        }
                    },
                )
            }
            recipePages(navController, twoPanes, home)
            settingsPages(navController, settings)
            composable<ShoppingDestination> { shopping(back) { navController.navigate(PantryStaplesDestination) } }
            planPage(navController, back)
        }
    }
}

/** The meal plan; a recipe opened from it is a page over it, on tablets too, so Back returns to the week. */
private fun NavGraphBuilder.planPage(navController: NavHostController, back: () -> Unit) {
    composable<PlanDestination> {
        PlanRoute(
            PlanNav(
                back = back,
                openRecipe = { navController.navigate(RecipeDestination(it, overPlan = true)) },
                startCooking = { id, servings -> navController.navigate(CookingDestination(id, servings = servings.toString())) },
                settings = { navController.navigate(MealPlanningDestination) { launchSingleTop = true } },
            ),
        )
    }
    composable<MealPlanningDestination> { MealPlanningRoute(onBack = back) }
}

/** The Library, a recipe's page and the editor. */
private fun NavGraphBuilder.recipePages(navController: NavHostController, twoPanes: Boolean, home: @Composable (HomeNav) -> Unit) {
    /** Back to the Library, which deletes [id] and offers Undo (LIB-2). */
    fun deleteRecipe(id: String) {
        runCatching { navController.getBackStackEntry<LibraryDestination>().savedStateHandle[DELETE_RECIPE] = id }
        navController.popBackStack<LibraryDestination>(inclusive = false)
    }

    composable<LibraryDestination> { entry ->
        val openRequest by entry.savedStateHandle.getStateFlow<String?>(OPEN_RECIPE, null).collectAsStateWithLifecycle()
        val deleteRequest by entry.savedStateHandle.getStateFlow<String?>(DELETE_RECIPE, null).collectAsStateWithLifecycle()
        val shortcut by entry.savedStateHandle.getStateFlow<String?>(SHORTCUT, null).collectAsStateWithLifecycle()
        val addedFromFile by entry.savedStateHandle.getStateFlow<String?>(ADDED_FROM_FILE, null).collectAsStateWithLifecycle()
        ClearFocusOnArrival()
        home(
            HomeNav(
                openRecipe = { navController.navigate(RecipeDestination(it)) },
                newRecipe = { navController.navigate(RecipeEditDestination()) },
                photos = { navController.navigate(CookbookPhotosDestination) { launchSingleTop = true } },
                imports = { navController.navigate(ImportsDestination) { launchSingleTop = true } },
                editRecipe = { navController.navigate(RecipeEditDestination(it)) },
                startCooking = { id, servings -> navController.navigate(CookingDestination(id, servings = servings.toString())) },
                shopping = { navController.navigate(ShoppingDestination) },
                plan = { navController.navigate(PlanDestination) { launchSingleTop = true } },
                settings = { navController.navigate(SettingsDestination) },
                openRequest = openRequest,
                onOpenHandled = { entry.savedStateHandle[OPEN_RECIPE] = null },
                deleteRequest = deleteRequest,
                onDeleteHandled = { entry.savedStateHandle[DELETE_RECIPE] = null },
                shortcut = shortcut,
                onShortcutHandled = { entry.savedStateHandle[SHORTCUT] = null },
                write = { navController.navigate(WriteRecipeDestination(it)) { launchSingleTop = true } },
                setUpAi = { navController.navigate(AiSetupDestination) { launchSingleTop = true } },
                backup = { navController.navigate(BackupDestination) { launchSingleTop = true } },
                aiSettings = { navController.navigate(AiSettingsDestination) { launchSingleTop = true } },
                foodDatabases = { navController.navigate(FoodDatabasesDestination) { launchSingleTop = true } },
                recipeFile = { navController.navigate(RecipeFileDestination(it)) },
                addedFromFile = addedFromFile,
                onAddedHandled = { entry.savedStateHandle[ADDED_FROM_FILE] = null },
            ),
        )
    }
    composable<RecipeDestination> { entry -> RecipePage(navController, entry.toRoute(), twoPanes, ::deleteRecipe) }
    composable<CookingDestination> { CookingRoute(onBack = { navController.popBackStack() }) }
    askPages(navController)
    importPages(navController, twoPanes)
    composable<RecipeEditDestination> { entry -> RecipeEditor(navController, entry, twoPanes, ::deleteRecipe) }
}

/** "Write it with AI" (DSC-4): queued, it goes to Imports, where it's written. */
private fun NavGraphBuilder.askPages(navController: NavHostController) {
    composable<WriteRecipeDestination> {
        WriteRecipeRoute(
            onBack = { navController.popBackStack() },
            // Queued: to Imports, where it's written; Back from there goes to the Library.
            onQueued = {
                navController.navigate(ImportsDestination) {
                    popUpTo<WriteRecipeDestination> { inclusive = true }
                    launchSingleTop = true
                }
            },
            // Over the Write page, so finishing the guide lands back on it (Forkcast's photo screen).
            onSetUpAi = { navController.navigate(AiSetupDestination) },
        )
    }
}

/**
 * After a checklist's Add: back to the Library, which says how many came in, and a single recipe opens too. When some
 * wait for review: to Imports, where they are (Phase 8.8). Either says what came in, with Undo.
 */
private fun NavHostController.afterAdding(added: AddedRecipes, twoPanes: Boolean) {
    if (added.reviewIds.isNotEmpty()) {
        navigate(ImportsDestination) {
            popUpTo<RecipeFileDestination> { inclusive = true }
            launchSingleTop = true
        }
        currentBackStackEntry?.savedStateHandle?.set(ADDED_FROM_FILE, added.encode())
        return
    }
    val library = runCatching { getBackStackEntry<LibraryDestination>() }.getOrNull()
    library?.savedStateHandle?.set(ADDED_FROM_FILE, added.encode())
    popBackStack<LibraryDestination>(inclusive = false)
    val one = added.recipeIds.singleOrNull() ?: return
    if (twoPanes) library?.savedStateHandle?.set(OPEN_RECIPE, one) else navigate(RecipeDestination(one))
}

/** Imports, the cookbook pages that feed it, and a recipe file's checklist. Review opens over Imports, so whatever review ends in is said there. */
private fun NavGraphBuilder.importPages(navController: NavHostController, twoPanes: Boolean) {
    // Review's From the PDF (Phase 8.11): the chosen cover goes back to the review that asked.
    composable<PdfPictureDestination> { entry ->
        val route = entry.toRoute<PdfPictureDestination>()
        PdfPictureRoute(route.source, route.page, onBack = { navController.popBackStack() }) { path ->
            navController.previousBackStackEntry?.savedStateHandle?.set(PDF_COVER, path)
            navController.popBackStack()
        }
    }
    composable<CookbookPhotosDestination> {
        CookbookPhotosRoute(
            onBack = { navController.popBackStack() },
            // Read pages: to Imports, where the photos' card is; Back from there goes to the Library.
            onQueued = {
                navController.navigate(ImportsDestination) {
                    popUpTo<CookbookPhotosDestination> { inclusive = true }
                    launchSingleTop = true
                }
            },
        )
    }
    composable<RecipeFileDestination> { entry ->
        RecipeFileRoute(
            entry.toRoute<RecipeFileDestination>().name,
            RecipeFileNav(
                onBack = { navController.popBackStack() },
                onAdded = { added -> navController.afterAdding(added, twoPanes) },
                onBackup = {
                    navController.navigate(BackupDestination) { popUpTo<RecipeFileDestination> { inclusive = true } }
                },
            ),
        )
    }
    composable<CookbookDestination> { entry ->
        CookbookChecklistRoute(entry.toRoute<CookbookDestination>().jobId, onBack = { navController.popBackStack() })
    }
    composable<ImportsDestination> { entry ->
        val saved by entry.savedStateHandle.getStateFlow(REVIEW_SAVED, false).collectAsStateWithLifecycle()
        val discard by entry.savedStateHandle.getStateFlow<String?>(DISCARD_IMPORT, null).collectAsStateWithLifecycle()
        val added by entry.savedStateHandle.getStateFlow<String?>(ADDED_FROM_FILE, null).collectAsStateWithLifecycle()
        ImportsRoute(
            onBack = { navController.popBackStack() },
            onReview = { navController.navigate(RecipeEditDestination(importJob = it)) },
            onChooseRecipes = { navController.navigate(CookbookDestination(it)) },
            onRecipeFile = { navController.navigate(RecipeFileDestination(it)) },
            result = ReviewResult(
                saved = saved,
                onSavedShown = { entry.savedStateHandle[REVIEW_SAVED] = false },
                discard = discard,
                onDiscardHandled = { entry.savedStateHandle[DISCARD_IMPORT] = null },
                added = added,
                onAddedHandled = { entry.savedStateHandle[ADDED_FROM_FILE] = null },
            ),
        )
    }
}

/** The editor, for a new or saved recipe and for review (IMP-9). */
@Composable
private fun RecipeEditor(navController: NavHostController, entry: NavBackStackEntry, twoPanes: Boolean, deleteRecipe: (String) -> Unit) {
    val reviewing = entry.toRoute<RecipeEditDestination>().importJob != null
    val pdfCover by entry.savedStateHandle.getStateFlow<String?>(PDF_COVER, null).collectAsStateWithLifecycle()
    RecipeEditorRoute(
        onSaved = { id ->
            val fromLibrary = navController.previousBackStackEntry?.destination?.hasRoute<LibraryDestination>() == true
            if (reviewing) {
                navController.previousBackStackEntry?.savedStateHandle?.set(REVIEW_SAVED, true)
                navController.popBackStack()
            } else if (fromLibrary && !twoPanes) {
                navController.navigate(RecipeDestination(id)) { popUpTo<RecipeEditDestination> { inclusive = true } }
            } else {
                if (fromLibrary) navController.previousBackStackEntry?.savedStateHandle?.set(OPEN_RECIPE, id)
                navController.popBackStack()
            }
        },
        onClose = { navController.popBackStack() },
        onDelete = deleteRecipe,
        onDiscardImport = { jobId ->
            navController.previousBackStackEntry?.savedStateHandle?.set(DISCARD_IMPORT, jobId)
            navController.popBackStack()
        },
        onOpenRecipe = { navController.navigate(RecipeDestination(it)) },
        pdf = PdfCoverNav(
            onOpen = { navController.navigate(PdfPictureDestination(it.source, it.page)) },
            chosen = pdfCover,
            onChosenHandled = { entry.savedStateHandle[PDF_COVER] = null },
        ),
    )
}

/**
 * Compose gives focus to the first field on screen whenever a window opens or a page comes back, and on the Library
 * that's the search field, which opens the keyboard over the list. Waits for the page to finish arriving: until the
 * page leaving is gone, focus can still move.
 */
@Composable
private fun ClearFocusOnArrival() {
    val focus = LocalFocusManager.current
    val window = LocalWindowInfo.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(Unit) {
        snapshotFlow { window.isWindowFocused }.first { it }
        lifecycle.currentStateFlow.first { it == Lifecycle.State.RESUMED }
        withFrameNanos { }
        focus.clearFocus(force = true)
    }
}

/** Settings and the pages under it, each a full page with a back arrow (SET-0). */
private fun NavGraphBuilder.settingsPages(navController: NavHostController, settings: @Composable (SettingsActions, () -> Unit) -> Unit) {
    val back: () -> Unit = { navController.popBackStack() }
    composable<SettingsDestination> {
        settings(
            SettingsActions(
                units = { navController.navigate(UnitsDestination) },
                cooking = { navController.navigate(CookingSettingsDestination) },
                mealTargets = { navController.navigate(MealTargetsDestination) },
                mealPlanning = { navController.navigate(MealPlanningDestination) },
                notifications = { navController.navigate(NotificationsDestination) },
                updates = { navController.navigate(UpdatesDestination) }.takeIf { Distribution.current.hasUpdater },
                ai = { navController.navigate(AiSettingsDestination) },
                imports = { navController.navigate(ImportSettingsDestination) },
                foodDatabases = { navController.navigate(FoodDatabasesDestination) },
                backup = { navController.navigate(BackupDestination) },
                appearance = { navController.navigate(AppearanceDestination) },
                language = { navController.navigate(LanguageDestination) },
                help = { navController.navigate(HelpDestination()) },
                about = { navController.navigate(AboutDestination) },
            ),
            back,
        )
    }
    composable<UnitsDestination> { UnitsRoute(onBack = back) }
    composable<CookingSettingsDestination> { CookingSettingsRoute(onBack = back, onPantry = { navController.navigate(PantryStaplesDestination) }) }
    composable<PantryStaplesDestination> { PantryStaplesRoute(onBack = back) }
    composable<ImportSettingsDestination> { ImportSettingsRoute(onBack = back) }
    composable<MealTargetsDestination> { MealTargetsRoute(onBack = back) }
    composable<NotificationsDestination> { NotificationsRoute(onBack = back) }
    composable<FoodDatabasesDestination> { FoodDatabasesRoute(onBack = back) }
    composable<BackupDestination> { BackupRoute(onBack = back) }
    aiPages(navController, back)
    composable<AppearanceDestination> { AppearanceRoute(onBack = back) }
    composable<LanguageDestination> { LanguageRoute(onBack = back) }
    composable<AboutDestination> {
        AboutRoute(
            onBack = back,
            onOpenUpdates = { navController.navigate(UpdatesDestination) },
            onOpenTerms = { navController.navigate(TermsDestination) },
            onOpenPrivacy = { navController.navigate(PrivacyPolicyDestination) },
            onOpenLicenses = { navController.navigate(LicensesDestination) },
        )
    }
    composable<TermsDestination> { TermsRoute(onBack = back) }
    composable<PrivacyPolicyDestination> { PrivacyPolicyScreen(onBack = back) }
    composable<LicensesDestination> { LicensesScreen(onBack = back) }
    composable<UpdatesDestination> { UpdatesRoute(onBack = back) }
    composable<HelpDestination> { HelpRoute(onBack = back) }
}

/** Settings › AI services, its editor and the setup guide, as in Forkcast. */
private fun NavGraphBuilder.aiPages(navController: NavHostController, back: () -> Unit) {
    composable<AiSettingsDestination> { entry ->
        val deleteRequest by entry.savedStateHandle.getStateFlow<String?>(DELETE_AI_PROFILE, null).collectAsStateWithLifecycle()
        AiSettingsRoute(
            onBack = back,
            onEditProfile = { id -> navController.navigate(AiProfileEditDestination(profileId = id)) },
            onAddAi = { navController.navigate(AiSetupDestination) },
            deleteRequest = deleteRequest,
            onDeleteHandled = { entry.savedStateHandle[DELETE_AI_PROFILE] = null },
        )
    }
    composable<AiProfileEditDestination> {
        AiProfileEditRoute(
            onBack = back,
            onDelete = { id ->
                runCatching { navController.getBackStackEntry<AiSettingsDestination>().savedStateHandle[DELETE_AI_PROFILE] = id }
                navController.popBackStack<AiSettingsDestination>(inclusive = false)
            },
        )
    }
    composable<AiSetupDestination> {
        AiSetupRoute(
            onClose = back,
            onAdvanced = {
                navController.navigate(AiProfileEditDestination(preset = AiProfileEditViewModel.OPENAI)) {
                    popUpTo<AiSetupDestination> { inclusive = true }
                }
            },
        )
    }
}

/** Back: the page underneath slides in from a quarter width to the left and brightens. [follow]: tracks a swipe. */
private fun backUnder(follow: Boolean): EnterTransition =
    slideInHorizontally(if (follow) Motion.follow() else Motion.change(Motion.LONG)) { -it / 4 } +
        fadeIn(if (follow) Motion.follow() else Motion.change(Motion.LONG), initialAlpha = Motion.BACK_UNDER_ALPHA)

/** Back: the current page slides all the way out to the right. [follow]: tracks a swipe. */
private fun backAway(follow: Boolean): ExitTransition =
    slideOutHorizontally(if (follow) Motion.follow() else Motion.change(Motion.LONG)) { it }
