package app.forkbook.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.forkbook.R
import app.forkbook.ui.home.EmptyDestination
import app.forkbook.ui.theme.Motion

/** The top-level destinations (NAV-1). Imports are reached from the Library, not from here. */
enum class TopDestination(
    val route: String,
    @param:StringRes val label: Int,
    @param:DrawableRes val icon: Int,
    @param:StringRes val emptyTitle: Int,
    @param:StringRes val emptyBody: Int,
) {
    LIBRARY("library", R.string.nav_library, R.drawable.ic_recipe, R.string.library_empty_title, R.string.library_empty_body),
    SHOPPING("shopping", R.string.nav_shopping, R.drawable.ic_shopping_cart, R.string.shopping_empty_title, R.string.shopping_empty_body),
    SETTINGS("settings", R.string.nav_settings, R.drawable.ic_settings, R.string.settings_empty_title, R.string.settings_empty_body),
}

/**
 * Bottom bar on phones, navigation rail on tablets and in landscape (NAV-1): the suite picks by window size.
 * [content] draws each destination; the default is its empty state, which keeps the shell testable alone.
 */
@Composable
fun ForkbookNavShell(
    start: TopDestination = TopDestination.LIBRARY,
    content: @Composable (TopDestination) -> Unit = { EmptyDestination(it) },
) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val current = backStack?.destination
    // Material colors the selected label with `secondary`, which is pine here; the accent is tomato.
    val selectedLabel = MaterialTheme.colorScheme.primary
    val itemColors = NavigationSuiteDefaults.itemColors(
        navigationBarItemColors = NavigationBarItemDefaults.colors(selectedTextColor = selectedLabel),
        navigationRailItemColors = NavigationRailItemDefaults.colors(selectedTextColor = selectedLabel),
    )

    NavigationSuiteScaffold(
        navigationSuiteItems = {
            TopDestination.entries.forEach { destination ->
                item(
                    selected = current?.hierarchy?.any { it.route == destination.route } == true,
                    onClick = {
                        navController.navigate(destination.route) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    icon = { Icon(painterResource(destination.icon), contentDescription = null) },
                    label = { Text(stringResource(destination.label)) },
                    colors = itemColors,
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        NavHost(
            navController = navController,
            startDestination = start.route,
            enterTransition = { fadeIn(Motion.enter()) },
            exitTransition = { fadeOut(Motion.exit()) },
        ) {
            TopDestination.entries.forEach { destination ->
                composable(destination.route) { content(destination) }
            }
        }
    }
}
