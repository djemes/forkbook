package app.forkbook.ui.cooking

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.domain.cooking.DockCorner
import app.forkbook.core.importer.VideoLinks
import app.forkbook.core.model.KitchenTimer
import app.forkbook.core.model.TimerState
import app.forkbook.core.model.UnitSystem
import app.forkbook.screens.SampleRecipes
import app.forkbook.ui.theme.ForkbookTheme
import app.forkbook.ui.video.PlayState
import app.forkbook.ui.video.VideoSession
import app.forkbook.ui.video.VideoUi
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Phase 8.16: the video in cooking mode: open and close, a ringing timer pauses it, TalkBack moves it, other apps' links. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class CookingVideoTest {

    @get:Rule val compose = createComposeRule()

    private val curry = SampleRecipes.curry
    private val base = CookingUiState(
        loaded = true,
        recipe = curry,
        content = CookingViewModel.build(curry, 4.0, UnitSystem.METRIC),
        servings = 4.0,
        page = 1,
    )

    private fun video(url: String = "https://youtu.be/aBcDeFgHiJk", online: Boolean = true) =
        CookingVideo(VideoUi(VideoLinks.parse(url)!!, previews = false), VideoSession(), shown = false, corner = DockCorner.BOTTOM_END) { online }

    @Test fun theTopBarOpensAndClosesTheVideo() {
        val video = video()
        compose.setContent { ForkbookTheme { CookingScreen(base, CookingActions(), ringProblem = null, fixedNow = 0L, video = video) } }
        compose.onNodeWithContentDescription("Show the video").performClick()
        assertThat(video.shown).isTrue()
        assertThat(video.session.state).isEqualTo(PlayState.PLAYING)
        compose.onNodeWithContentDescription("Full screen").assertIsDisplayed()
        // The top bar's button and the card's × both say Hide; the top bar's comes first.
        compose.onAllNodesWithContentDescription("Hide the video")[0].performClick()
        assertThat(video.shown).isFalse()
        assertThat(video.session.state).isEqualTo(PlayState.READY)
    }

    @Test fun withNoConnectionItSaysSoAndStaysClosed() {
        val video = video(online = false)
        compose.setContent { ForkbookTheme { CookingScreen(base, CookingActions(), ringProblem = null, fixedNow = 0L, video = video) } }
        compose.onNodeWithContentDescription("Show the video").performClick()
        assertThat(video.shown).isFalse()
        compose.onNodeWithText("Video needs an internet connection").assertExists()
    }

    @Test fun aRingingTimerPausesTheVideo() {
        val video = video().apply { shown = true }
        var state by mutableStateOf(base)
        compose.setContent { ForkbookTheme { CookingScreen(state, CookingActions(), ringProblem = null, fixedNow = 0L, video = video) } }
        assertThat(video.pauses).isEqualTo(0)
        state = base.copy(timers = listOf(KitchenTimer("t", "Simmer", durationMs = 60_000L, endsAt = 0L, state = TimerState.RINGING)))
        compose.waitForIdle()
        assertThat(video.pauses).isEqualTo(1)
    }

    @Test fun talkBackMovesTheVideoToAnotherCorner() {
        val video = video().apply { shown = true }
        compose.setContent { ForkbookTheme { CookingScreen(base, CookingActions(), ringProblem = null, fixedNow = 0L, video = video) } }
        val handle = compose.onNode(SemanticsMatcher("has move actions") { node ->
            node.config.contains(SemanticsActions.CustomActions) && node.config[SemanticsActions.CustomActions].any { it.label == "Move the video to the top left" }
        })
        handle.fetchSemanticsNode().config[SemanticsActions.CustomActions].first { it.label == "Move the video to the top left" }.action()
        compose.waitForIdle()
        assertThat(video.corner).isEqualTo(DockCorner.TOP_START)
    }

    @Test fun aVideoThatPlaysElsewhereOpensThere() {
        val video = video("https://www.instagram.com/reel/AbC123/")
        compose.setContent { ForkbookTheme { CookingScreen(base, CookingActions(), ringProblem = null, fixedNow = 0L, video = video) } }
        compose.onNodeWithContentDescription("Open in Instagram").assertIsDisplayed()
    }
}
