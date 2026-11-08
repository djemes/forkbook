package app.forkbook.ui.library

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.model.LibraryQuery
import app.forkbook.core.model.Origin
import app.forkbook.core.model.RecipeSummary
import app.forkbook.ui.theme.ForkbookTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** "Pin to top" in the Library (LIB-13): the Pinned section, the pin in the selection bar, Reorder. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-port-xxhdpi")
class LibraryPinsTest {
    @get:Rule val compose = createComposeRule()

    private fun summary(id: String, title: String, pin: Long? = null) =
        RecipeSummary(id, title, null, Origin.MANUAL, null, false, false, null, 1.0, null, 0L, null, pinOrder = pin)

    private var pinned = mutableListOf<String>()
    private var reorders = 0
    private val moves = mutableListOf<Pair<String, Int>>()

    private fun library(recipes: List<RecipeSummary>) = compose.setContent {
        var selection by remember { mutableStateOf(emptySet<String>()) }
        var reordering by remember { mutableStateOf(false) }
        ForkbookTheme {
            LibraryScreen(
                state = LibraryUiState(LibraryQuery(), recipes, loaded = true, selection = selection, reordering = reordering),
                actions = LibraryActions(
                    onToggleSelected = { selection = if (it in selection) selection - it else selection + it },
                    onClearSelection = { selection = emptySet() },
                    onPinSelected = {
                        pinned += selection
                        selection = emptySet()
                    },
                    onReorderPins = {
                        reorders++
                        reordering = !reordering
                    },
                    onMovePinBy = { id, delta -> moves += id to delta },
                ),
                snackbar = remember { SnackbarHostState() },
            )
        }
    }

    @Test fun pinnedRecipesHeadTheListUnderPinned() {
        library(listOf(summary("a", "Apple pie"), summary("b", "Banana bread", pin = 0), summary("c", "Carrot cake", pin = 1)))
        compose.onNodeWithContentDescription("Pinned, 2 recipes").assertIsDisplayed()
        compose.onNodeWithText("Reorder").assertIsDisplayed()
        val top = { title: String -> compose.onNodeWithText(title).fetchSemanticsNode().boundsInRoot.top }
        assertThat(top("Banana bread")).isLessThan(top("Carrot cake"))
        assertThat(top("Carrot cake")).isLessThan(top("Apple pie"))
    }

    @Test fun nothingPinnedMeansNoPinnedHeading() {
        library(listOf(summary("a", "Apple pie")))
        compose.onNodeWithContentDescription("Pinned", substring = true).assertDoesNotExist()
    }

    @Test fun oneRecipePinnedHasNoReorder() {
        library(listOf(summary("a", "Apple pie", pin = 0), summary("b", "Banana bread")))
        compose.onNodeWithContentDescription("Pinned, 1 recipe").assertIsDisplayed()
        compose.onNodeWithText("Reorder").assertDoesNotExist()
    }

    @Test fun touchAndHoldThenThePinPinsTheSelection() {
        library(listOf(summary("a", "Apple pie"), summary("b", "Banana bread")))
        compose.onNodeWithText("Banana bread").performTouchInput { longClick() }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Pin to top").performClick()
        assertThat(pinned).containsExactly("b")
        // The star is a different thing, with its own words.
        compose.onNodeWithText("Banana bread").performTouchInput { longClick() }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Add to favorites").assertIsDisplayed()
    }

    @Test fun reorderShowsHandlesAndDoneEndsIt() {
        library(listOf(summary("a", "Apple pie", pin = 0), summary("b", "Banana bread", pin = 1), summary("c", "Carrot cake")))
        compose.onNodeWithText("Reorder").performClick()
        compose.onNodeWithText("Drag the handles to change the order.").assertIsDisplayed()
        compose.onNodeWithText("Done").assertIsDisplayed()
        assertThat(compose.onAllNodes(hasContentDescription("Drag to reorder")).fetchSemanticsNodes().size).isEqualTo(2)
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithText("Reorder").assertIsDisplayed()
        assertThat(reorders).isEqualTo(2)
    }
}
