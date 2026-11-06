package app.forkbook.ui.backup

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasSetTextAction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.R
import app.forkbook.core.data.backup.BackupCounts
import app.forkbook.core.data.backup.BackupPreview
import app.forkbook.core.data.backup.folder.CleanupPlan
import app.forkbook.core.data.backup.folder.FolderFile
import app.forkbook.core.data.backup.folder.FolderProblem
import app.forkbook.core.data.backup.folder.FolderStatus
import app.forkbook.core.model.BackupSettings
import app.forkbook.core.model.RetentionPreset
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onNodeWithContentDescription
import app.forkbook.ui.theme.ForkbookTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** SET-6: the backup buttons wait for a password, and a restore shows what's in the file before anything changes. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class BackupScreenTest {

    @get:Rule val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val events = mutableListOf<BackupEvent>()

    private fun show(state: BackupUiState = BackupUiState(), hasPassword: Boolean) = compose.setContent {
        ForkbookTheme {
            BackupScreen(state, onEvent = { events += it }, onRestore = {}, onBack = {}, hasPassword = hasPassword, exampleName = "2026-10-29_0300_forkbook-backup.forkbook")
        }
    }

    @Test fun withoutAPasswordBackUpNowSaysWhyInsteadOfSaving() {
        show(hasPassword = false)
        compose.onNodeWithText(context.getString(R.string.backup_now)).performClick()
        compose.onNodeWithText(context.getString(R.string.backup_needs_password)).assertIsDisplayed()
        assertThat(events).isEmpty()
    }

    @Test fun withAPasswordBackUpNowAndShareGoAhead() {
        show(hasPassword = true)
        compose.onNodeWithText(context.getString(R.string.backup_now)).performClick()
        compose.onNodeWithText(context.getString(R.string.backup_share)).performClick()
        assertThat(events).containsExactly(BackupEvent.BackUpNow, BackupEvent.BackUpAndShare).inOrder()
    }

    @Test fun theUnencryptedCopyIsAlwaysThereAndWarnsFirst() {
        show(hasPassword = false)
        compose.onNodeWithText(context.getString(R.string.backup_unencrypted)).performScrollTo().performClick()
        assertThat(events).containsExactly(BackupEvent.AskUnencrypted)
    }

    @Test fun thePreviewShowsWhatsInTheFileAndNamesCustomServers() {
        val preview = BackupPreview(null, "1.0.0", BackupCounts(recipes = 42, shoppingItems = 6, aiServices = 1, reviews = 3), aiServers = listOf("192.168.1.20:11434"))
        show(BackupUiState(dialog = BackupDialog.Preview(preview, isSafetyBackup = false, covers = 30, keys = 2)), hasPassword = true)
        compose.onNodeWithText(context.getString(R.string.backup_preview_recipes, 42)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.backup_preview_reviews, 3)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.backup_preview_covers, 30)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.backup_preview_keys, 2)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.backup_ai_servers, "192.168.1.20:11434")).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.backup_replace_ellipsis)).performClick()
        compose.onNodeWithText(context.getString(R.string.backup_merge)).performClick()
        assertThat(events).containsExactly(BackupEvent.AskReplace, BackupEvent.Merge).inOrder()
    }

    @Test fun theUnlockDialogTakesThePassword() {
        show(BackupUiState(dialog = BackupDialog.Password(wrong = false)), hasPassword = false)
        compose.onNodeWithText(context.getString(R.string.backup_unlock)).assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextInput("a long backup password")
        compose.onNodeWithText(context.getString(R.string.backup_unlock)).assertIsEnabled().performClick()
        assertThat(events).containsExactly(BackupEvent.Unlock("a long backup password"))
    }

    @Test fun firstRunsRestoreOffersOneRestoreButton() {
        val preview = BackupPreview(null, "1.0.0", BackupCounts(recipes = 42, shoppingItems = 0, aiServices = 0), aiServers = emptyList())
        compose.setContent {
            ForkbookTheme { BackupDialogs(BackupDialog.Preview(preview, isSafetyBackup = false), onEvent = { events += it }, newPhone = true) }
        }
        compose.onNodeWithText(context.getString(R.string.backup_merge)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.backup_replace_ellipsis)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.onb_restore_confirm)).performClick()
        assertThat(events).containsExactly(BackupEvent.Replace)
    }

    // Automatic backup, Forkcast's tests for its section.

    @Composable
    private fun Scrolling(content: @Composable () -> Unit) =Column(Modifier.verticalScroll(rememberScrollState())) { content() }

    private fun status(chosen: Boolean, settings: BackupSettings = BackupSettings(), problem: FolderProblem? = null, hasPassword: Boolean = true) =
        FolderStatus(if (chosen) "content://tree/1" else null, if (chosen) "Backups" else null, settings, null, problem, hasPassword = hasPassword)

    @Test fun noFolderYetOffersToChooseOne() {
        var chose = false
        compose.setContent {
            ForkbookTheme { AutoBackupSection(AutoBackupUiState(status(chosen = false)), AutoBackupActions(chooseFolder = { chose = true })) }
        }
        compose.onNodeWithText("Automatic backup").assertIsDisplayed()
        compose.onNodeWithText("Choose a folder").performClick()
        assertThat(chose).isTrue()
        compose.onNodeWithText("Delete old backups").assertDoesNotExist()
    }

    @Test fun folderChosenShowsDaysTimeRetentionAndCleanup() {
        val log = mutableListOf<String>()
        compose.setContent {
            ForkbookTheme {
                Scrolling {
                    AutoBackupSection(
                        AutoBackupUiState(status(chosen = true)),
                        AutoBackupActions(
                            cleanup = { log += "cleanup" },
                            toggleDay = { log += "day $it" },
                            setRetention = { log += "keep $it" },
                        ),
                    )
                }
            }
        }
        compose.onNodeWithText("Saving to: Backups").assertIsDisplayed()
        // Monday is on by default.
        compose.onNodeWithContentDescription("Monday, on").assertIsDisplayed()
        compose.onNodeWithContentDescription("Wednesday, off").performClick()
        compose.onNodeWithText("Android may move background work a little", substring = true).performScrollTo().assertExists()
        compose.onNodeWithText("The last 7, plus one a month for 6 months.").performScrollTo().assertExists()
        compose.onNodeWithText("Long-term").performScrollTo().performClick()
        compose.onNodeWithText("Delete old backups").performScrollTo().performClick()
        assertThat(log).containsExactly("day 3", "keep ${RetentionPreset.LONG_TERM}", "cleanup").inOrder()
    }

    @Test fun theSwitchAsksForAPasswordWhenThereIsNone() {
        val log = mutableListOf<String>()
        compose.setContent {
            ForkbookTheme {
                AutoBackupSection(
                    AutoBackupUiState(status(chosen = true, hasPassword = false)),
                    AutoBackupActions(needPassword = { log += "ask" }, setAuto = { log += "auto $it" }),
                )
            }
        }
        compose.onNodeWithText("Needs a backup password").assertIsDisplayed()
        compose.onNodeWithText("Back up automatically").performClick()
        assertThat(log).containsExactly("ask")
        compose.onNodeWithContentDescription("Monday, on").assertDoesNotExist()
    }

    @Test fun aLostFolderSaysWhatToDo() {
        compose.setContent {
            ForkbookTheme { AutoBackupSection(AutoBackupUiState(status(chosen = true, problem = FolderProblem.FOLDER_LOST)), AutoBackupActions()) }
        }
        compose.onNodeWithText("Choose a folder again", substring = true).assertIsDisplayed()
    }

    @Test fun cleanupDialogNamesWhatGoesAndWhatStays() {
        var confirmed = false
        val keep = FolderFile("k", "2026-10-26_0300_forkbook-backup.forkbook", null, null)
        val old = listOf(FolderFile("a", "2026-10-19_0300_forkbook-backup.forkbook", null, null))
        compose.setContent {
            ForkbookTheme {
                AutoBackupSection(
                    AutoBackupUiState(status(chosen = true), cleanup = CleanupPlan.Ready(keep, old)),
                    AutoBackupActions(confirmCleanup = { confirmed = true }),
                )
            }
        }
        compose.onNodeWithText("Delete 1 old backup?").assertIsDisplayed()
        compose.onNodeWithText("Kept: 2026-10-26_0300_forkbook-backup.forkbook", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Delete").performClick()
        assertThat(confirmed).isTrue()
    }
}
