package app.forkbook.navigation

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.R
import app.forkbook.ui.theme.ForkbookTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-port-xxhdpi")
class ShellNavigationTest {

    @get:Rule val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun tappingADestinationOpensIt() {
        compose.setContent { ForkbookTheme { ForkbookNavShell() } }
        compose.onNodeWithText(context.getString(R.string.library_empty_title)).assertIsDisplayed()

        compose.onNodeWithText(context.getString(R.string.nav_shopping)).performClick()
        compose.onNodeWithText(context.getString(R.string.shopping_empty_title)).assertIsDisplayed()
    }
}
