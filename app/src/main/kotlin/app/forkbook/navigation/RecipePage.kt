package app.forkbook.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.NavHostController
import app.forkbook.ui.detail.DetailNav
import app.forkbook.ui.detail.RecipeDetailRoute

/** One recipe as a page. In a window wide enough for two panes, the Library shows it beside the list instead. */
@Composable
internal fun RecipePage(navController: NavHostController, route: RecipeDestination, wide: Boolean, onDelete: (String) -> Unit) {
    val id = route.id
    // Opened from the plan, it stays a page over it, and so do the versions opened from it.
    val twoPanes = wide && !route.overPlan
    // The window got wide (a tablet turned, a phone unfolded). Other versions opened on the way here go too (LIB-17).
    if (twoPanes) {
        LaunchedEffect(Unit) {
            runCatching { navController.getBackStackEntry<LibraryDestination>().savedStateHandle[OPEN_RECIPE] = id }
            navController.popBackStack<LibraryDestination>(inclusive = false)
        }
    }
    RecipeDetailRoute(
        id = id,
        onBack = { navController.popBackStack() },
        onEdit = { navController.navigate(RecipeEditDestination(id)) },
        onDelete = { onDelete(id) },
        onOpen = { navController.navigate(route.copy(id = it)) { popUpTo<RecipeDestination> { inclusive = true } } },
        onStartCooking = { servings -> navController.navigate(CookingDestination(id, servings = servings.toString())) },
        // Adapt queued: to Imports, where it's adapted; Back from there comes back to this recipe.
        nav = DetailNav(
            imports = { navController.navigate(ImportsDestination) { launchSingleTop = true } },
            setUpAi = { navController.navigate(AiSetupDestination) { launchSingleTop = true } },
            version = { navController.navigate(route.copy(id = it)) },
        ),
    )
}
