package app.forkbook.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.forkbook.core.data.settings.AppSettings
import app.forkbook.ui.editor.RecipeEditorRoute
import app.forkbook.ui.editor.RecipeEditorViewModel
import app.forkbook.ui.home.EmptyDestination
import app.forkbook.ui.library.LibraryRoute
import app.forkbook.ui.settings.FoodDatabasesRoute
import app.forkbook.ui.settings.LicensesScreen
import app.forkbook.ui.settings.SettingsActions
import app.forkbook.ui.settings.SettingsScreen
import app.forkbook.ui.settings.SettingsViewModel
import app.forkbook.ui.theme.Motion
import kotlinx.coroutines.flow.first

private const val ROUTE_MAIN = "main"
private const val ROUTE_EDITOR = "editor?${RecipeEditorViewModel.ARG_RECIPE_ID}={${RecipeEditorViewModel.ARG_RECIPE_ID}}"
private const val ROUTE_LICENSES = "licenses"
private const val ROUTE_FOOD_DATABASES = "food-databases"
private const val KEY_OPEN_RECIPE = "openRecipe"

private fun editorRoute(recipeId: String?) = if (recipeId == null) "editor" else "editor?${RecipeEditorViewModel.ARG_RECIPE_ID}=$recipeId"

/**
 * The whole app: the navigation shell, plus full-screen pages (the editor, licenses) that cover it.
 */
@Composable
fun ForkbookApp(versionName: String) {
    val nav = rememberNavController()
    val focus = LocalFocusManager.current
    val window = LocalWindowInfo.current
    // A new window focuses the Library's search field by itself, which opens the keyboard over the bottom bar.
    LaunchedEffect(Unit) {
        snapshotFlow { window.isWindowFocused }.first { it }
        withFrameNanos { }
        focus.clearFocus(force = true)
    }
    NavHost(
        navController = nav,
        startDestination = ROUTE_MAIN,
        enterTransition = { fadeIn(Motion.enter()) },
        exitTransition = { fadeOut(Motion.exit()) },
    ) {
        composable(ROUTE_MAIN) { entry ->
            val openRequest by entry.savedStateHandle.getStateFlow<String?>(KEY_OPEN_RECIPE, null).collectAsStateWithLifecycle()
            ForkbookNavShell { destination ->
                when (destination) {
                    TopDestination.LIBRARY -> LibraryRoute(
                        openRequest = openRequest,
                        onOpenHandled = { entry.savedStateHandle[KEY_OPEN_RECIPE] = null },
                        onCreate = { nav.navigate(editorRoute(null)) },
                        onEdit = { nav.navigate(editorRoute(it)) },
                    )
                    TopDestination.SHOPPING -> EmptyDestination(destination)
                    TopDestination.SETTINGS -> SettingsRoute(
                        versionName,
                        onFoodDatabases = { nav.navigate(ROUTE_FOOD_DATABASES) },
                        onLicenses = { nav.navigate(ROUTE_LICENSES) },
                    )
                }
            }
        }
        composable(
            ROUTE_EDITOR,
            arguments = listOf(
                navArgument(RecipeEditorViewModel.ARG_RECIPE_ID) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) {
            RecipeEditorRoute(
                onSaved = { id ->
                    nav.previousBackStackEntry?.savedStateHandle?.set(KEY_OPEN_RECIPE, id)
                    nav.popBackStack()
                },
                onClose = { nav.popBackStack() },
            )
        }
        composable(ROUTE_LICENSES) { LicensesScreen(onBack = { nav.popBackStack() }) }
        composable(ROUTE_FOOD_DATABASES) { FoodDatabasesRoute(onBack = { nav.popBackStack() }) }
    }
}

@Composable
private fun SettingsRoute(versionName: String, onFoodDatabases: () -> Unit, onLicenses: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    SettingsScreen(
        settings = settings ?: AppSettings(),
        versionName = versionName,
        actions = SettingsActions(
            onTheme = viewModel::setTheme,
            onDynamicColor = viewModel::setDynamicColor,
            onFoodDatabases = onFoodDatabases,
            onLicenses = onLicenses,
        ),
    )
}
