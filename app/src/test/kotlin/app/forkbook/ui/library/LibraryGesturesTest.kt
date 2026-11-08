package app.forkbook.ui.library

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.model.LibraryLayout
import app.forkbook.core.model.LibraryQuery
import app.forkbook.core.model.Origin
import app.forkbook.core.model.RecipeSummary
import app.forkbook.ui.theme.ForkbookTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Forkcast's list gestures (LIB-10). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-port-xxhdpi")
class LibraryGesturesTest {
    @get:Rule val compose = createComposeRule()

    private val recipes = listOf(summary("a", "Apple pie"), summary("b", "Banana bread"))
    private val deleted = mutableListOf<String>()
    private var opened: String? = null

    private fun summary(id: String, title: String) = RecipeSummary(id, title, null, Origin.MANUAL, null, false, false, null, 1.0, null, 0L, null)

    private fun library(layout: LibraryLayout = LibraryLayout.LIST) = compose.setContent {
        var selection by remember { mutableStateOf(emptySet<String>()) }
        ForkbookTheme {
            LibraryScreen(
                state = LibraryUiState(LibraryQuery(), recipes, loaded = true, layout = layout, selection = selection),
                actions = LibraryActions(
                    onOpen = { opened = it },
                    onDelete = { deleted += it },
                    onToggleSelected = { selection = if (it in selection) selection - it else selection + it },
                    onClearSelection = { selection = emptySet() },
                ),
                snackbar = remember { SnackbarHostState() },
            )
        }
    }

    @Test fun swipingARowLeftDeletesIt() {
        library()
        compose.onNodeWithText("Apple pie").performTouchInput { swipeLeft() }
        compose.waitForIdle()
        assertThat(deleted).containsExactly("a")
    }

    @Test fun aTapOpens() {
        library()
        compose.onNodeWithText("Apple pie").performClick()
        assertThat(opened).isEqualTo("a")
    }

    @Test fun longPressSelectsAndTheBarAndCountShow() {
        library()
        compose.onNodeWithContentDescription("Add").assertIsDisplayed()
        compose.onNodeWithText("Apple pie").performTouchInput { longClick() }
        compose.waitForIdle()
        compose.onNodeWithText("1 selected").assertIsDisplayed()
        compose.onNodeWithContentDescription("Clear selection").assertIsDisplayed()
        compose.onNodeWithContentDescription("Add").assertDoesNotExist()
    }

    @Test fun whileSelectingATapAddsToTheSelectionInsteadOfOpening() {
        library()
        compose.onNodeWithText("Apple pie").performTouchInput { longClick() }
        compose.waitForIdle()
        compose.onNodeWithText("Banana bread").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("2 selected").assertIsDisplayed()
        assertThat(opened).isNull()
    }

    @Test fun whileSelectingASwipeDoesNothing() {
        library()
        compose.onNodeWithText("Apple pie").performTouchInput { longClick() }
        compose.waitForIdle()
        compose.onNodeWithText("Banana bread").performTouchInput { swipeLeft() }
        compose.waitForIdle()
        assertThat(deleted).isEmpty()
    }

    @Test fun theBarClearsTheSelectionAndTheHeaderReturns() {
        library()
        compose.onNodeWithText("Apple pie").performTouchInput { longClick() }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Clear selection").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Library").assertIsDisplayed()
        compose.onNodeWithContentDescription("Add").assertIsDisplayed()
    }

    @Test fun aGridCardSelectsButDoesntSwipe() {
        library(LibraryLayout.GRID)
        compose.onNodeWithText("Apple pie").performTouchInput { swipeLeft() }
        compose.waitForIdle()
        assertThat(deleted).isEmpty()
        compose.onNodeWithText("Apple pie").performTouchInput { longClick() }
        compose.waitForIdle()
        compose.onNodeWithText("1 selected").assertIsDisplayed()
    }
}
