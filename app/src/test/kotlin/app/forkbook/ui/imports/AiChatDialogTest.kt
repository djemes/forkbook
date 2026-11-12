package app.forkbook.ui.imports

import android.content.ClipboardManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.ui.theme.ForkbookTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** IMP-14: Add › Use an AI chat explains the steps and copies the whole template. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class AiChatDialogTest {

    @get:Rule val compose = createComposeRule()

    @Test fun addSheetOpensIt() {
        var opened = false
        compose.setContent { ForkbookTheme { AddSheetContent(0, AddActions(onAiChat = { opened = true })) } }
        compose.onNodeWithText("Use an AI chat").performClick()
        assertThat(opened).isTrue()
    }

    @Test fun copiesTheTemplateAndCloses() {
        var closed = false
        compose.setContent { ForkbookTheme { AiChatDialog(onDismiss = { closed = true }) } }
        compose.onNodeWithText("1. Copy the AI template.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Copy the AI template").performClick()
        assertThat(closed).isTrue()

        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val copied = context.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString()
        assertThat(copied).startsWith("Turn the recipes I give you")
        assertThat(copied).contains("\"format\": \"forkbook-recipes\"")
        assertThat(copied).endsWith("The recipes:\n")
    }

    /** Phase 8.17: an older template's answer is refused with the new template one tap away. */
    @Test fun anOlderTemplatesAnswerOffersTheNewTemplate() {
        compose.setContent {
            ForkbookTheme {
                app.forkbook.ui.recipefile.RecipeFileScreen(
                    app.forkbook.ui.recipefile.RecipeFileState(loaded = true, problem = app.forkbook.core.data.backup.RecipeFileProblem.OLDER_TEMPLATE),
                    app.forkbook.ui.recipefile.RecipeFileActions(),
                )
            }
        }
        compose.onNodeWithText("This was made with an older AI template", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Copy the AI template").performClick()
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val copied = context.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString()
        assertThat(copied).contains("\"version\": 2")
    }
}
