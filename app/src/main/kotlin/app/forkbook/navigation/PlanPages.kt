package app.forkbook.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import app.forkbook.ui.plan.MealPlanningRoute
import app.forkbook.ui.plan.PlanNav
import app.forkbook.ui.plan.PlanRoute
import app.forkbook.ui.taste.TasteRoute

/** The meal plan; a recipe opened from it is a page over it, on tablets too, so Back returns to the week. */
internal fun NavGraphBuilder.planPage(navController: NavHostController, back: () -> Unit) {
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
    composable<MealPlanningDestination> { MealPlanningRoute(onBack = back, onTaste = { navController.navigate(TasteDestination) { launchSingleTop = true } }) }
    composable<TasteDestination> { TasteRoute(onBack = back) }
}
