package app.forkbook.navigation

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ActivityScenario
import app.forkbook.ui.library.LibraryActions
import app.forkbook.ui.library.LibraryScreen
import app.forkbook.ui.library.LibraryUiState
import app.forkbook.ui.settings.SettingsActions
import app.forkbook.ui.settings.SettingsScreen
import app.forkbook.ui.shopping.ShoppingActions
import app.forkbook.ui.shopping.ShoppingScreen
import app.forkbook.ui.shopping.ShoppingUiState
import app.forkbook.ui.theme.ForkbookTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The one home and the two pages its header opens, on every size CLAUDE.md rule 10 names, light and dark, so UI can
 * be checked with no emulator. Record with `recordRoborazziDebug`, on purpose.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class ShellScreenshotTest(private val size: ScreenSize, private val night: Boolean) {

    enum class ScreenSize(val window: String, val density: String) {
        // The planned S25-class size, and a narrower phone in case the real one is closer to this.
        PHONE("w411dp-h891dp-port", "xxhdpi"),
        NARROW_PHONE("w360dp-h780dp-port", "xxhdpi"),
        TABLET_PORTRAIT("w800dp-h1280dp-port", "xhdpi"),
        TABLET_LANDSCAPE("w1280dp-h800dp-land", "xhdpi"),
    }

    @get:Rule val compose = createEmptyComposeRule()

    private val pages = mapOf<String, @Composable () -> Unit>(
        "library" to { LibraryScreen(LibraryUiState(loaded = true), LibraryActions(), remember { SnackbarHostState() }) },
        "shopping" to { ShoppingScreen(ShoppingUiState(loaded = true), ShoppingActions()) },
        "settings" to { SettingsScreen(onBack = {}, actions = SettingsActions()) },
    )

    // Each page opens directly: a tap leaves a fading ripple, different in every run.
    @Test fun everyPage() {
        RuntimeEnvironment.setQualifiers("${size.window}-${if (night) "night" else "notnight"}-${size.density}")
        val theme = if (night) "dark" else "light"
        pages.forEach { (name, page) ->
            ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
                scenario.onActivity { it.setContent { ForkbookTheme { page() } } }
                compose.waitForIdle()
                compose.onRoot().captureRoboImage("src/test/screenshots/${size.name.lowercase()}_${theme}_$name.png")
            }
        }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}, night={1}")
        fun params(): List<Array<Any>> =
            ScreenSize.entries.flatMap { listOf(arrayOf<Any>(it, false), arrayOf<Any>(it, true)) }
    }
}
