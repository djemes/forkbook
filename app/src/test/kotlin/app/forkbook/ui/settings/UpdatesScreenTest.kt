package app.forkbook.ui.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.update.UpdateCheck
import app.forkbook.core.network.update.Release
import app.forkbook.core.network.update.ReleaseAsset
import app.forkbook.ui.theme.ForkbookTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Settings › Updates' main path, as in Forkcast: What's new before Download and install, and the token under Advanced. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-port-xxhdpi")
class UpdatesScreenTest {
    @get:Rule val compose = createComposeRule()

    private val release = Release("v1.1.0", null, "- Faster search", "p", ReleaseAsset("Forkbook-v1.1.0.apk", "a", 10))

    @Test fun aNewVersionShowsWhatsNewThenDownloads() {
        val downloads = mutableListOf<Release>()
        compose.setContent {
            ForkbookTheme {
                UpdatesScreen("1.0.0", {}, UpdatesState(ui = UpdateUi.Result(UpdateCheck.Available(release))), UpdatesActions(download = { downloads += it }))
            }
        }
        compose.onNodeWithText("Version 1.1.0 is available.").assertIsDisplayed()
        compose.onNodeWithText("What's new").assertIsDisplayed()
        compose.onNodeWithText("• Faster search").assertIsDisplayed()
        compose.onNodeWithText("Download and install").performClick()
        assertThat(downloads).containsExactly(release)
    }

    @Test fun withoutATokenItSaysWhereToAddOne() {
        compose.setContent {
            ForkbookTheme { UpdatesScreen("1.0.0", {}, UpdatesState(ui = UpdateUi.Result(UpdateCheck.NeedsToken)), UpdatesActions()) }
        }
        compose.onNodeWithText("checking needs a GitHub token", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Open Releases on GitHub").assertIsDisplayed()
        compose.onNodeWithText("Advanced").performScrollTo().performClick()
        compose.onNodeWithText("A GitHub token is needed only while Forkbook's GitHub project is private.").performScrollTo().assertIsDisplayed()
    }
}
