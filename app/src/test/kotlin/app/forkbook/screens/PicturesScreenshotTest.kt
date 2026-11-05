package app.forkbook.screens

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ActivityScenario
import app.forkbook.core.data.settings.ImportSettings
import app.forkbook.core.model.ImportJob
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.ImportProblem
import app.forkbook.core.model.ImportStatus
import app.forkbook.core.model.PictureFetch
import app.forkbook.core.model.PictureState
import app.forkbook.ui.imports.ImportActions
import app.forkbook.ui.imports.ImportsScreen
import app.forkbook.ui.settings.ImportSettingsScreen
import app.forkbook.ui.theme.ForkbookTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Phase 8.10: pictures downloading in Imports, the ones that couldn't be, and Settings › Imports. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class PicturesScreenshotTest(private val size: ScreensScreenshotTest.ScreenSize, private val night: Boolean) {

    @get:Rule val compose = createEmptyComposeRule()

    private val name get() = "${size.name.lowercase()}_${if (night) "dark" else "light"}"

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

    private val titles = listOf("Margherita pizza", "Lentil soup", "Pão de queijo", "Lemon tart", "Chicken curry")

    private fun entry(id: String, status: ImportStatus, states: List<PictureState>, problem: ImportProblem? = null) = ImportJob(
        id = id,
        createdAt = 0L,
        kind = ImportKind.PICTURES,
        input = "",
        status = status,
        problem = problem,
        pictures = states.mapIndexed { i, s -> PictureFetch("https://example.com/$i.jpg", titles[i % titles.size], recipeId = "r$i", state = s) },
    )

    private val cards = listOf(
        entry("a", ImportStatus.FETCHING, List(24) { if (it < 9) PictureState.DONE else PictureState.WAITING }),
        entry(
            "b",
            ImportStatus.NEEDS_INPUT,
            listOf(PictureState.DONE, PictureState.FAILED, PictureState.DONE, PictureState.FAILED, PictureState.DONE),
            ImportProblem.PICTURES_FAILED,
        ),
    )

    @Test fun pictures() = capture("${name}_imports_pictures") { ImportsScreen(cards, {}, ImportActions()) }

    @Test fun importSettings() = capture("${name}_settings_imports") { ImportSettingsScreen(ImportSettings(), {}, onBack = {}) }

    @Test fun largeText() {
        if (size != ScreensScreenshotTest.ScreenSize.PHONE) return
        capture("${name}_imports_pictures_font200", fontScale = 2f) { ImportsScreen(cards, {}, ImportActions()) }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} night={1}")
        fun params(): List<Array<Any>> = ScreensScreenshotTest.params()
    }
}
