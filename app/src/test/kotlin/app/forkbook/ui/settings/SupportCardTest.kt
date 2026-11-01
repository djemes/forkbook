package app.forkbook.ui.settings

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.Distribution
import app.forkbook.GuideLinks
import app.forkbook.R
import app.forkbook.ui.theme.ForkbookTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The Ko-fi card at the top of Settings, and Support Forkbook in About (SET-10). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class SupportCardTest {

    @get:Rule val compose = createComposeRule()

    private val opened = mutableListOf<String>()
    private val uriHandler = object : UriHandler {
        override fun openUri(uri: String) {
            opened += uri
        }
    }
    private var undone = 0

    private fun settings(darkTheme: Boolean = false, fontScale: Float = 1f) {
        compose.setContent {
            var shown by remember { mutableStateOf(true) }
            val density = LocalDensity.current
            CompositionLocalProvider(LocalUriHandler provides uriHandler, LocalDensity provides Density(density.density, fontScale)) {
                ForkbookTheme(darkTheme = darkTheme) {
                    SettingsScreen(
                        onBack = {},
                        actions = SettingsActions(),
                        supportCard = SupportCardState(
                            shown,
                            "https://ko-fi.com/example",
                            onHide = { shown = false },
                            onUndoHide = {
                                undone++
                                shown = true
                            },
                        ),
                    )
                }
            }
        }
    }

    @Test fun tapOpensTheKofiPage() {
        settings()
        compose.onNodeWithText("Support on Ko-fi").assertIsDisplayed()
        compose.onNodeWithText("Free and ad-free. Tips help keep it that way.").assertIsDisplayed()
        compose.onNodeWithText("Support on Ko-fi").performClick()
        assertThat(opened).containsExactly("https://ko-fi.com/example")
    }

    @Test fun hideRemovesItPointsToAboutAndCanBeUndone() {
        settings()
        compose.onNodeWithContentDescription("Hide the Ko-fi card").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Support on Ko-fi").assertDoesNotExist()
        compose.onNodeWithText("Hidden. You can still support Forkbook from Settings › About.").assertIsDisplayed()
        compose.onNodeWithText("Undo").performClick()
        compose.waitForIdle()
        assertThat(undone).isEqualTo(1)
        compose.onNodeWithText("Support on Ko-fi").assertIsDisplayed()
    }

    @Test fun fitsInDarkThemeAtDoubleFontScale() {
        settings(darkTheme = true, fontScale = 2f)
        compose.onNodeWithText("Support on Ko-fi").assertIsDisplayed()
        compose.onNodeWithContentDescription("Hide the Ko-fi card").assertIsDisplayed()
    }

    @Test fun aToolsMessageStaysAfterItsCleared() {
        compose.setContent {
            var message by remember { mutableStateOf<Int?>(R.string.support_card_hidden) }
            ForkbookTheme { SettingsScreen(onBack = {}, actions = SettingsActions(), message = message, onMessageShown = { message = null }) }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Hidden. You can still support Forkbook from Settings › About.").assertIsDisplayed()
    }

    @Test fun noCardWithoutTheDonationLink() {
        compose.setContent { ForkbookTheme { SettingsScreen(onBack = {}, actions = SettingsActions(), supportCard = null) } }
        compose.onNodeWithText("Support on Ko-fi").assertDoesNotExist()
    }

    @Test fun aboutKeepsTheSupportSectionWithTheCardHidden() {
        compose.setContent {
            CompositionLocalProvider(LocalUriHandler provides uriHandler) {
                ForkbookTheme { AboutScreen(versionName = "1.0.0", versionCode = 1, donationUrl = "https://ko-fi.com/example", onBack = {}) }
            }
        }
        compose.onNodeWithText("Support Forkbook").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Forkbook is free and open source. If it helps you, you can leave a tip. Tips are voluntary and don\'t unlock anything.").assertExists()
        compose.onNodeWithText("Support on Ko-fi").performScrollTo().performClick()
        assertThat(opened).containsExactly("https://ko-fi.com/example")
    }

    @Test fun onlyTheGithubBuildHasTheLink() {
        assertThat(Distribution.GITHUB.hasDonationLink).isTrue()
        assertThat(Distribution.PLAY.hasDonationLink).isFalse()
        assertThat(GuideLinks.DONATION).startsWith("https://ko-fi.com/")
    }
}
