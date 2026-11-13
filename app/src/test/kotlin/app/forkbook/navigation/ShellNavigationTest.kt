package app.forkbook.navigation

import android.content.Context
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.R
import app.forkbook.ui.library.LibraryActions
import app.forkbook.ui.library.LibraryScreen
import app.forkbook.ui.library.LibraryUiState
import app.forkbook.ui.settings.SettingsScreen
import app.forkbook.ui.shopping.ShoppingActions
import app.forkbook.ui.shopping.ShoppingScreen
import app.forkbook.ui.shopping.ShoppingUiState
import app.forkbook.ui.theme.ForkbookTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** NAV-1: one home, and Shopping list and Settings one tap away as full pages, at every window size. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-port-xxhdpi")
class ShellNavigationTest {

    @get:Rule val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun library() = context.getString(R.string.nav_library)

    private fun openApp() = compose.setContent {
        ForkbookTheme {
            ForkbookNavHost(
                startWithOnboarding = false,
                settings = { actions, onBack -> SettingsScreen(onBack = onBack, actions = actions) },
                home = { nav ->
                    LibraryScreen(
                        LibraryUiState(loaded = true),
                        LibraryActions(onShopping = nav.shopping, onSettings = nav.settings),
                        remember { SnackbarHostState() },
                    )
                },
                shopping = { onBack, _ -> ShoppingScreen(ShoppingUiState(loaded = true), ShoppingActions(onBack = onBack)) },
            )
        }
    }

    private fun opensAndComesBack(page: Int, sign: Int) {
        openApp()
        compose.onNodeWithContentDescription(context.getString(page)).performClick()
        compose.onNodeWithText(context.getString(sign)).assertIsDisplayed()

        compose.onNodeWithContentDescription(context.getString(R.string.action_back)).performClick()
        compose.onNodeWithText(library()).assertIsDisplayed()
    }

    @Test fun shoppingListIsOneTapFromTheLibrary() = opensAndComesBack(R.string.nav_shopping, R.string.shopping_empty_title)

    @Test fun settingsIsOneTapFromTheLibrary() = opensAndComesBack(R.string.nav_settings, R.string.settings_units)

    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    @Test fun aTabletHasTheSameOneHome() = opensAndComesBack(R.string.nav_settings, R.string.settings_units)

    /** A tab or rail item would repeat these words as labels; the header has only icons. */
    @Test fun noBottomBarOrRail() {
        openApp()
        compose.onAllNodesWithText(library()).assertCountEquals(1)
        compose.onAllNodesWithText(context.getString(R.string.nav_settings)).assertCountEquals(0)
        compose.onAllNodesWithText(context.getString(R.string.nav_shopping)).assertCountEquals(0)
    }

    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    @Test fun noRailOnATablet() = noBottomBarOrRail()
}
