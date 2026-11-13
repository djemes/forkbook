package app.forkbook.ui.library

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.backup.folder.BackupNotice
import app.forkbook.core.data.secrets.MissingKey
import app.forkbook.core.data.secrets.MissingKeysRepository
import app.forkbook.core.model.LibraryQuery
import app.forkbook.core.model.Origin
import app.forkbook.core.model.RecipeSummary
import app.forkbook.testing.FakeClearedRecipesNotice
import app.forkbook.testing.FakeFolderBackupRepository
import app.forkbook.testing.FakeMissingKeysRepository
import app.forkbook.ui.theme.ForkbookTheme
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** "Add your API keys again" and "Time for a backup" above the recipes, as Forkcast's Today shows them. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-port-xxhdpi")
class LibraryNoticesTest {
    @get:Rule val compose = createComposeRule()

    private val recipes = listOf(RecipeSummary("a", "Apple pie", null, Origin.MANUAL, null, false, false, null, 1.0, null, 0L, null))
    private val log = mutableListOf<String>()
    private val actions = NoticeActions(
        addKeys = { log += "keys ai=$it" },
        dismissKeys = { log += "keys not now" },
        backUp = { log += "back up" },
        dismissBackup = { log += "backup not now" },
    )

    @Before fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun reset() = Dispatchers.resetMain()

    private fun library(notices: LibraryNotices, query: LibraryQuery = LibraryQuery()) = compose.setContent {
        ForkbookTheme {
            LibraryScreen(
                state = LibraryUiState(query, recipes, loaded = true),
                actions = LibraryActions(),
                snackbar = remember { SnackbarHostState() },
                notices = { LibraryNoticeCards(notices, actions) },
            )
        }
    }

    @Test fun theCardsNameTheKeysAndOpenWhereTheyreFixed() {
        library(LibraryNotices(listOf(MissingKey("ai:1", "Gemini"), MissingKey(MissingKeysRepository.USDA, null)), BackupNotice.REMINDER))
        compose.onNodeWithText("Add your API keys again").assertIsDisplayed()
        compose.onNodeWithText("Gemini, USDA food database", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Time for a backup").assertIsDisplayed()
        compose.onNodeWithText("Add keys").performClick()
        compose.onNodeWithText("Back up").performClick()
        assertThat(log).containsExactly("keys ai=true", "back up").inOrder()
        compose.onNodeWithText("Apple pie").assertIsDisplayed()
    }

    /** Forkcast's crash card, last of the three: Not now forgets the report. */
    @Test fun theCrashCardComesLast() {
        val crashActions = actions.copy(dismissCrash = { log += "crash not now" })
        compose.setContent {
            ForkbookTheme {
                LibraryScreen(
                    state = LibraryUiState(LibraryQuery(), recipes, loaded = true),
                    actions = LibraryActions(),
                    snackbar = remember { SnackbarHostState() },
                    notices = { LibraryNoticeCards(LibraryNotices(backup = BackupNotice.REMINDER, crash = true), crashActions) },
                )
            }
        }
        compose.onNodeWithText("Forkbook closed unexpectedly").assertIsDisplayed()
        compose.onNodeWithText("Save report…").assertIsDisplayed()
        compose.onAllNodesWithText("Not now")[1].performClick()
        assertThat(log).containsExactly("crash not now")
    }

    @Test fun notSearchResults() {
        library(LibraryNotices(backup = BackupNotice.REMINDER), LibraryQuery(text = "apple"))
        compose.onNodeWithText("Time for a backup").assertDoesNotExist()
    }

    @Test fun notNowPutsThemOff() = kotlinx.coroutines.test.runTest {
        val backups = FakeFolderBackupRepository().apply { noticeState.value = BackupNotice.REMINDER }
        val keys = FakeMissingKeysRepository(listOf(MissingKey(MissingKeysRepository.YOUTUBE, null)))
        val cleared = FakeClearedRecipesNotice(due = true)
        val vm = LibraryNoticesViewModel(backups, keys, cleared)
        val collected = vm.state.first { !it.isEmpty }
        assertThat(collected.missingKeys).hasSize(1)
        vm.dismissKeys().join()
        vm.dismissBackup().join()
        vm.dismissCleared().join()
        assertThat(backups.noticeState.value).isNull()
        assertThat(keys.state.value).isEmpty()
        assertThat(cleared.state.value).isFalse()
    }

    /** Phase 8.17: once, over an emptied Library, the betas' recipes were removed; Copy copies the template and the card goes. */
    @Test fun theRemovedRecipesCardShowsOverAnEmptyLibrary() {
        val cardActions = actions.copy(copyTemplate = { log += "copy" }, dismissCleared = { log += "cleared not now" })
        compose.setContent {
            ForkbookTheme {
                LibraryScreen(
                    state = LibraryUiState(LibraryQuery(), emptyList(), loaded = true),
                    actions = LibraryActions(),
                    snackbar = remember { SnackbarHostState() },
                    notices = { LibraryNoticeCards(LibraryNotices(recipesCleared = true), cardActions) },
                )
            }
        }
        compose.onNodeWithText("Recipes from older versions were removed").assertIsDisplayed()
        compose.onNodeWithText("Copy the AI template").performClick()
        compose.onNodeWithText("Not now").performClick()
        assertThat(log).containsExactly("copy", "cleared not now").inOrder()
    }
}
