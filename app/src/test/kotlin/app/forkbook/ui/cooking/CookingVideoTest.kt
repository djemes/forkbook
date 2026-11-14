package app.forkbook.ui.cooking

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.domain.cooking.DockSpot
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

/**
 * Phase 8.16 and the owner's feedback of 2026-11-13: the video in cooking mode is only the video; a tap shows its
 * controls, which hide after 3 seconds or at the next tap; press and hold drags it; a ringing timer pauses it.
 */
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

    private fun video(url: String = "https://youtu.be/aBcDeFgHiJk", online: Boolean = true, shown: Boolean = false, hint: MoveHint = MoveHint.NEVER) =
        CookingVideo(VideoUi(VideoLinks.parse(url)!!, previews = false), VideoSession(), shown = shown, spot = DockSpot.BOTTOM_END, hint = hint) { online }

    private fun show(video: CookingVideo, state: CookingUiState = base) =
        compose.setContent { ForkbookTheme { CookingScreen(state, CookingActions(), ringProblem = null, fixedNow = 0L, video = video) } }

    private fun frame() = compose.onNodeWithContentDescription("Recipe video")

    @Test fun theTopBarOpensAndClosesTheVideo() {
        val video = video()
        show(video)
        compose.onNodeWithContentDescription("Show the video").performClick()
        assertThat(video.shown).isTrue()
        assertThat(video.session.state).isEqualTo(PlayState.PLAYING)
        // Only the video: no buttons until it's tapped.
        frame().assertIsDisplayed()
        compose.onNodeWithContentDescription("Full screen").assertDoesNotExist()
        compose.onNodeWithContentDescription("Hide the video").performClick()
        assertThat(video.shown).isFalse()
        assertThat(video.session.state).isEqualTo(PlayState.READY)
    }

    @Test fun aTapShowsTheControlsWhichHideAfterThreeSecondsOrAtTheNextTap() {
        val video = video(shown = true)
        show(video)
        frame().performTouchInput { click(center) }
        compose.onNodeWithContentDescription("Full screen").assertExists()
        compose.onNodeWithContentDescription("Back 10 seconds").assertExists()
        compose.onNodeWithContentDescription("Forward 10 seconds").assertExists()
        compose.onNodeWithContentDescription("Pause").assertExists()
        compose.mainClock.advanceTimeBy(3_500)
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Full screen").assertDoesNotExist()

        frame().performTouchInput { click(center) }
        compose.onNodeWithContentDescription("Full screen").assertExists()
        frame().performTouchInput { click(center) }
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Full screen").assertDoesNotExist()
    }

    @Test fun theControlsPlayPauseAndSeek() {
        val video = video(shown = true).apply { session.seconds = 30 }
        show(video)
        frame().performTouchInput { click(center) }
        compose.onNodeWithContentDescription("Pause").performClick()
        assertThat(video.session.playing).isFalse()
        compose.onNodeWithContentDescription("Play").assertExists()
        compose.onNodeWithContentDescription("Back 10 seconds").performClick()
        assertThat(video.session.seconds).isEqualTo(20)
        compose.onNodeWithContentDescription("Forward 10 seconds").performClick()
        assertThat(video.session.seconds).isEqualTo(30)
    }

    @Test fun holdingThenDraggingMovesItAndNeverShowsTheControls() {
        val video = video(shown = true)
        show(video)
        frame().performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            repeat(10) { moveBy(Offset(-30f, -50f)) }
            up()
        }
        compose.waitForIdle()
        assertThat(video.spot).isEqualTo(DockSpot.TOP_START)
        compose.onNodeWithContentDescription("Full screen").assertDoesNotExist()
    }

    // At a phone's density, where the card is 240 dp of 411 (at 1 px per dp it's nearly as wide as the window).
    @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    @Test fun itCanRestAtTheTopAndBottomCentreToo() {
        val video = video(shown = true)
        show(video)
        frame().performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            // From the bottom right to the middle of the top.
            repeat(10) { moveBy(Offset(-22f, -150f)) }
            up()
        }
        compose.waitForIdle()
        assertThat(video.spot).isEqualTo(DockSpot.TOP_CENTER)
        frame().performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            repeat(10) { moveBy(Offset(0f, 150f)) }
            up()
        }
        compose.waitForIdle()
        assertThat(video.spot).isEqualTo(DockSpot.BOTTOM_CENTER)
    }

    @Test fun theMoveHintShowsOnceThenNeverAgain() {
        var due = true
        val hint = MoveHint({ due }, { due = false })
        val video = video(hint = hint)
        show(video)
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription("Show the video").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText("Hold and drag to move").assertIsDisplayed()
        assertThat(due).isFalse()
        compose.mainClock.advanceTimeBy(4_500)
        compose.onNodeWithText("Hold and drag to move").assertDoesNotExist()
        compose.mainClock.autoAdvance = true
        // Closed and opened again: not again.
        compose.onNodeWithContentDescription("Hide the video").performClick()
        compose.onNodeWithContentDescription("Show the video").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Hold and drag to move").assertDoesNotExist()
    }

    @Test fun touchingTheVideoPutsTheHintAway() {
        val video = video(shown = true, hint = MoveHint({ true }, {}))
        show(video)
        compose.onNodeWithText("Hold and drag to move").assertIsDisplayed()
        frame().performTouchInput { click(center) }
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        compose.onNodeWithText("Hold and drag to move").assertDoesNotExist()
    }

    @Test fun aQuickSwipeDoesNothing() {
        val video = video(shown = true)
        show(video)
        frame().performTouchInput { swipe(center, center.copy(x = 0f), durationMillis = 100) }
        compose.waitForIdle()
        assertThat(video.spot).isEqualTo(DockSpot.BOTTOM_END)
        compose.onNodeWithContentDescription("Full screen").assertDoesNotExist()
    }

    @Test fun aVideoFilesControlsSitOverIt() {
        val video = video("https://example.com/videos/soup.mp4", shown = true)
        show(video)
        frame().performTouchInput { click(center) }
        compose.onNodeWithContentDescription("Pause").assertExists()
        compose.onNodeWithContentDescription("Full screen").assertExists()
    }

    @Test fun withNoConnectionItSaysSoAndStaysClosed() {
        val video = video(online = false)
        show(video)
        compose.onNodeWithContentDescription("Show the video").performClick()
        assertThat(video.shown).isFalse()
        compose.onNodeWithText("Video needs an internet connection").assertExists()
    }

    @Test fun aRingingTimerPausesTheVideo() {
        val video = video(shown = true)
        var state by mutableStateOf(base)
        compose.setContent { ForkbookTheme { CookingScreen(state, CookingActions(), ringProblem = null, fixedNow = 0L, video = video) } }
        assertThat(video.pauses).isEqualTo(0)
        state = base.copy(timers = listOf(KitchenTimer("t", "Simmer", durationMs = 60_000L, endsAt = 0L, state = TimerState.RINGING)))
        compose.waitForIdle()
        assertThat(video.pauses).isEqualTo(1)
    }

    @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    @Test fun talkBackHasAnActionForTheCentresToo() {
        val video = video(shown = true)
        show(video)
        val actions = frame().fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertThat(actions.map { it.label }).containsAtLeast("Move the video to the top center", "Move the video to the bottom center")
        actions.first { it.label == "Move the video to the bottom center" }.action()
        compose.waitForIdle()
        assertThat(video.spot).isEqualTo(DockSpot.BOTTOM_CENTER)
    }

    @Test fun talkBackMovesTheVideoToAnotherCorner() {
        val video = video(shown = true)
        show(video)
        val handle = compose.onNode(
            SemanticsMatcher("has move actions") { node ->
                node.config.contains(SemanticsActions.CustomActions) && node.config[SemanticsActions.CustomActions].any { it.label == "Move the video to the top left" }
            },
        )
        handle.fetchSemanticsNode().config[SemanticsActions.CustomActions].first { it.label == "Move the video to the top left" }.action()
        compose.waitForIdle()
        assertThat(video.spot).isEqualTo(DockSpot.TOP_START)
        val actions = frame().fetchSemanticsNode().config[SemanticsActions.CustomActions].map { it.label }
        assertThat(actions).contains("Move the video to the bottom right")
        assertThat(actions).doesNotContain("Move the video to the top left")
    }

    @Test fun aVideoThatPlaysElsewhereOpensThere() {
        val video = video("https://www.instagram.com/reel/AbC123/")
        show(video)
        compose.onNodeWithContentDescription("Open in Instagram").assertIsDisplayed()
    }
}
