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
        val preview = BackupPreview(null, "1.0.0", BackupCounts(recipes = 42, shoppingItems = 6, aiServices = 1), aiServers = listOf("192.168.1.20:11434"))
        show(BackupUiState(dialog = BackupDialog.Preview(preview, isSafetyBackup = false, covers = 30, keys = 2)), hasPassword = true)
        compose.onNodeWithText(context.getString(R.string.backup_preview_recipes, 42)).assertIsDisplayed()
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
}
