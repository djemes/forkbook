package app.forkbook.screens

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ActivityScenario
import app.forkbook.core.data.update.UpdateCheck
import app.forkbook.core.network.update.Release
import app.forkbook.core.network.update.ReleaseAsset
import app.forkbook.ui.common.SecretText
import app.forkbook.ui.settings.UpdateUi
import app.forkbook.ui.settings.UpdatesActions
import app.forkbook.ui.settings.UpdatesScreen
import app.forkbook.ui.settings.UpdatesState
import app.forkbook.ui.theme.ForkbookTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Phase 8: Settings › Updates, Forkcast's page as it was while private, with a newer version, up to date, and no token. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class UpdatesScreenshotTest(private val size: ScreensScreenshotTest.ScreenSize, private val night: Boolean) {

    @get:Rule val compose = createEmptyComposeRule()

    private val name get() = "${size.name.lowercase()}_${if (night) "dark" else "light"}"
    private val phone get() = size == ScreensScreenshotTest.ScreenSize.PHONE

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

    private val release = Release(
        tag = "v1.1.0",
        name = "Forkbook 1.1.0",
        notes = "- **Shopping list** sorts by aisle.\n- Cooking mode keeps your place after a call.",
        pageUrl = "https://github.com/djemes/forkbook/releases/tag/v1.1.0",
        apk = ReleaseAsset("Forkbook-v1.1.0.apk", "https://api.github.com/a/1", 31_000_000),
    )

    @Composable
    private fun Screen(ui: UpdateUi, token: SecretText? = SecretText("github_pat_example_0000")) =
        UpdatesScreen(versionName = "1.0.0", onBack = {}, state = UpdatesState(ui = ui, token = token), actions = UpdatesActions())

    @Test fun available() = capture("${name}_updates") { Screen(UpdateUi.Result(UpdateCheck.Available(release))) }

    @Test fun upToDate() = capture("${name}_updates_up_to_date") { Screen(UpdateUi.Result(UpdateCheck.UpToDate("v1.0.0"))) }

    @Test fun needsToken() = capture("${name}_updates_no_token") { Screen(UpdateUi.Result(UpdateCheck.NeedsToken), token = null) }

    @Test fun availableLargeText() {
        if (!phone) return
        capture("${name}_updates_font200", fontScale = 2f) { Screen(UpdateUi.Result(UpdateCheck.Available(release))) }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} night={1}")
        fun params(): List<Array<Any>> = ScreensScreenshotTest.params()
    }
}
