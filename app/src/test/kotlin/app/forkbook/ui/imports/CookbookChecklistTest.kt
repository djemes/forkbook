package app.forkbook.ui.imports

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.model.CookbookCandidate
import app.forkbook.core.model.ImportJob
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.ImportProblem
import app.forkbook.core.model.ImportStatus
import app.forkbook.core.model.RecipeDraft
import app.forkbook.ui.help.HelpEntry
import app.forkbook.ui.theme.ForkbookTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The cookbook checklist's happy path (IMP-8): untick one, import the rest. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class CookbookChecklistTest {

    @get:Rule val compose = createComposeRule()

    private val candidates = listOf(
        CookbookCandidate("Roasted Tomato Soup", 4, 4),
        CookbookCandidate("A note on ovens", 5, 5, sure = false),
        CookbookCandidate("Chicken Noodle Soup", 6, 7),
    )

    @Test fun untickOneAndImportTheRest() {
        var state by mutableStateOf(ChecklistState(loaded = true, bookTitle = "The Weeknight Kitchen", candidates = candidates, picked = setOf(0, 2)))
        var imported: Set<Int>? = null
        compose.setContent {
            ForkbookTheme {
                CookbookChecklistScreen(
                    state = state,
                    onBack = {},
                    actions = ChecklistActions(
                        onToggle = { i -> state = state.copy(picked = if (i in state.picked) state.picked - i else state.picked + i) },
                        onSelectNone = { state = state.copy(picked = emptySet()) },
                        onImport = { imported = state.picked },
                    ),
                )
            }
        }
        compose.onNodeWithText("Pages 6–7").assertExists()
        compose.onNodeWithText("Page 5 · Might not be a recipe").assertExists()
        compose.onNodeWithText("A note on ovens").assertIsOff()
        compose.onNodeWithText("Import 2 recipes").assertIsEnabled()
        compose.onNodeWithText("Chicken Noodle Soup").performClick()
        compose.onNodeWithText("Import 1 recipe").performClick()
        assertThat(imported).containsExactly(0)

        compose.onNodeWithText("Select none").performClick()
        compose.onNodeWithText("Tick at least one recipe to import.").assertExists()
        compose.onNodeWithText("Import 0 recipes").assertIsNotEnabled()
    }

    @Test fun importedRecipesStayTickedAndCantBeTickedAgain() {
        val done = candidates.mapIndexed { i, c -> if (i == 0) c.copy(childId = "child") else c }
        compose.setContent {
            ForkbookTheme { CookbookChecklistScreen(ChecklistState(loaded = true, candidates = done, picked = setOf(2)), {}, ChecklistActions()) }
        }
        compose.onNodeWithText("Roasted Tomato Soup").assertIsOn().assertIsNotEnabled()
        compose.onNodeWithText("Page 4 · Imported").assertExists()
    }

    @Test fun aCookbooksCardSaysWhatWasFoundAndWhereItsRecipesAre() {
        val book = ImportJob(
            "b", 0L, ImportKind.PDF, "Weeknight Kitchen.pdf", status = ImportStatus.CANDIDATES_READY, candidates = candidates, bookTitle = "The Weeknight Kitchen",
        )
        var chosen: String? = null
        var jobs by mutableStateOf(listOf(book))
        compose.setContent { ForkbookTheme { ImportsScreen(jobs, {}, ImportActions(onChooseRecipes = { chosen = it })) } }
        compose.onNodeWithText("3 recipes found").assertExists()
        compose.onNodeWithText("In The Weeknight Kitchen. Choose the ones to import.").assertExists()
        compose.onNodeWithText("Choose recipes").performClick()
        assertThat(chosen).isEqualTo("b")

        // Two imported: one ready, one still being read, and one left on the checklist.
        val imported = book.copy(candidates = candidates.mapIndexed { i, c -> if (i != 1) c.copy(childId = "c$i") else c })
        val ready = ImportJob("c0", 1L, ImportKind.TEXT, "…", status = ImportStatus.READY_FOR_REVIEW, parentJobId = "b", draft = RecipeDraft(title = "Roasted Tomato Soup"))
        val waiting = ImportJob(
            "c1", 2L, ImportKind.TEXT, "…", status = ImportStatus.QUEUED, parentJobId = "b", aiStep = app.forkbook.core.model.AiStep.PARSE_TEXT,
            draft = RecipeDraft(title = "Chicken Noodle Soup"),
        )
        jobs = listOf(waiting, ready, imported)
        compose.onNodeWithText("The Weeknight Kitchen").assertExists()
        compose.onNodeWithText("Ready to review: 1\nStill being read: 1\n1 more is on the checklist.").assertExists()
        // The waiting recipe says which one it is.
        compose.onNodeWithText("Chicken Noodle Soup").assertExists()
    }

    @Test fun pdfProblemsHaveHelp() {
        val pdf = ImportJob("p", 0L, ImportKind.PDF, "book.pdf", status = ImportStatus.FAILED)
        listOf(ImportProblem.PDF_LOCKED, ImportProblem.PDF_UNREADABLE, ImportProblem.PDF_TOO_LARGE, ImportProblem.NO_RECIPE).forEach {
            assertThat(pdf.help(it)).isEqualTo(HelpEntry.IMPORT_PDF)
        }
        assertThat(ImportStage.of(pdf.copy(status = ImportStatus.FETCHING, pagesRead = 10, pageCount = 40))).isEqualTo(ImportStage.ReadingBook(10, 40))
        assertThat(ImportStage.of(pdf.copy(status = ImportStatus.CANDIDATES_READY, candidates = candidates))).isEqualTo(ImportStage.Book)
    }
}
