package app.forkbook.screens

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ActivityScenario
import app.forkbook.core.model.AiStep
import app.forkbook.core.model.CookbookCandidate
import app.forkbook.core.model.ImportJob
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.ImportProblem
import app.forkbook.core.model.ImportStatus
import app.forkbook.core.model.RecipeDraft
import app.forkbook.ui.imports.ChecklistActions
import app.forkbook.ui.imports.ChecklistState
import app.forkbook.ui.imports.CookbookChecklistScreen
import app.forkbook.ui.imports.ImportActions
import app.forkbook.ui.imports.ImportsScreen
import app.forkbook.ui.theme.ForkbookTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Cookbooks (Phase 5.3): the cookbook's cards in Imports and the checklist. The PDF tile is in the Add sheet's shots. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class CookbookScreenshotTest(private val size: ScreensScreenshotTest.ScreenSize, private val night: Boolean) {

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

    private val candidates = listOf(
        CookbookCandidate("Roasted Tomato Soup", 4, 4),
        CookbookCandidate("Red Lentil and Coconut Soup", 5, 5),
        CookbookCandidate("Chicken Noodle Soup", 6, 7),
        CookbookCandidate("Sopa de Feijão Preto", 8, 8),
        CookbookCandidate("Leek and Potato Soup", 8, 8),
        CookbookCandidate("A note on ovens", 9, 9, sure = false),
        CookbookCandidate("Lemon Chicken Thighs", 10, 10),
        CookbookCandidate("Spaghetti with Garlic and Chili", 10, 10),
    )

    private val checklist = ChecklistState(
        loaded = true,
        bookTitle = "The Weeknight Kitchen",
        candidates = candidates.mapIndexed { i, c -> if (i == 0) c.copy(childId = "c0") else c },
        picked = setOf(1, 2, 3, 4, 6, 7),
    )

    private val book = ImportJob(
        "b", STARTED, ImportKind.PDF, "Weeknight Kitchen.pdf", status = ImportStatus.CANDIDATES_READY, candidates = candidates, bookTitle = "The Weeknight Kitchen",
    )

    private val reading = ImportJob("r", STARTED + 1, ImportKind.PDF, "Family recipes.pdf", status = ImportStatus.FETCHING, pagesRead = 30, pageCount = 120)

    private val cards = listOf(
        reading,
        book,
        ImportJob("l", STARTED - 1, ImportKind.PDF, "Locked.pdf", status = ImportStatus.FAILED, problem = ImportProblem.PDF_LOCKED),
    )

    /** After "Import": the book's card, one recipe ready, one waiting its turn for an AI. */
    private val batch = listOf(
        ImportJob(
            "c1", STARTED + 2, ImportKind.TEXT, "…", status = ImportStatus.QUEUED, parentJobId = "b", aiStep = AiStep.PARSE_TEXT,
            draft = RecipeDraft(title = "Chicken Noodle Soup"),
        ),
        ImportJob(
            "c0", STARTED + 1, ImportKind.TEXT, "…", status = ImportStatus.READY_FOR_REVIEW, parentJobId = "b",
            draft = RecipeDraft(title = "Roasted Tomato Soup", cookbookTitle = "The Weeknight Kitchen", cookbookPage = "4"),
        ),
        book.copy(candidates = candidates.mapIndexed { i, c -> if (i < 2) c.copy(childId = "c$i") else c }),
    )

    @Test fun checklist() = capture("${name}_cookbook_checklist") { CookbookChecklistScreen(checklist, {}, ChecklistActions()) }

    @Test fun cards() = capture("${name}_imports_cookbook") { ImportsScreen(cards, {}, ImportActions()) }

    @Test fun batch() = capture("${name}_imports_cookbook_batch") { ImportsScreen(batch, {}, ImportActions()) }

    @Test fun largeText() {
        if (size != ScreensScreenshotTest.ScreenSize.PHONE) return
        capture("${name}_cookbook_checklist_font200", fontScale = 2f) { CookbookChecklistScreen(checklist, {}, ChecklistActions()) }
        capture("${name}_imports_cookbook_font200", fontScale = 2f) { ImportsScreen(cards, {}, ImportActions()) }
    }

    companion object {
        private const val STARTED = 1_794_000_600_000L

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} night={1}")
        fun params(): List<Array<Any>> = ScreensScreenshotTest.params()
    }
}
