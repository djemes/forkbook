package app.forkbook.ui.cooking

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.model.KitchenTimer
import app.forkbook.core.model.Rating
import app.forkbook.core.model.Step
import app.forkbook.core.model.TimerState
import app.forkbook.core.model.UnitSystem
import app.forkbook.screens.SampleRecipes
import app.forkbook.ui.theme.ForkbookTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The main path: from "Before you start" through a step, a timer, and "Done cooking". */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class CookingScreenTest {

    @get:Rule val compose = createComposeRule()

    private val curry = SampleRecipes.curry
    private val base = CookingUiState(
        loaded = true,
        recipe = curry,
        content = CookingViewModel.build(curry, 4.0, UnitSystem.METRIC),
        servings = 4.0,
    )

    @Test fun throughARecipe() {
        val requests = mutableListOf<TimerRequest>()
        var note: String? = null
        compose.setContent {
            ForkbookTheme {
                CookingScreen(base, CookingActions(onTimer = { requests += it }, onDone = { note = it }), ringProblem = null, fixedNow = 0L)
            }
        }
        compose.onNodeWithText("Before you start").assertIsDisplayed()
        compose.onNodeWithText("Start").performClick()
        compose.waitForIdle()

        compose.onNodeWithText("Step 1 of 4").assertIsDisplayed()
        // The pages next door are composed too, so "For this step" can show up more than once.
        compose.onAllNodesWithText("For this step").onFirst().assertIsDisplayed()
        compose.onNodeWithText("Fry · 8 minutes").performClick()
        assertThat(requests.single()).isEqualTo(TimerRequest("Fry", 0, 8 * 60_000L))

        repeat(3) {
            compose.onNodeWithText("Next").performClick()
            compose.waitForIdle()
        }
        compose.onNodeWithText("Step 4 of 4").assertIsDisplayed()
        compose.onNode(hasText("Finish") and hasClickAction()).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Add a note (optional)").performTextInput("Used less salt")
        compose.onNodeWithText("Done cooking").performClick()
        assertThat(note).isEqualTo("Used less salt")
    }

    /** "How was it?" comes after Done cooking, and a tap on the picked rating takes it back (LIB-9). */
    @Test fun ratingAfterCooking() {
        var state by mutableStateOf(base.copy(page = 5, finished = true))
        compose.setContent {
            ForkbookTheme {
                CookingScreen(state, CookingActions(onRate = { state = state.copy(recipe = curry.copy(rating = it)) }), ringProblem = null)
            }
        }
        compose.onNodeWithText("How was it?").assertIsDisplayed()
        compose.onNodeWithText("Liked it").performClick()
        assertThat(state.recipe!!.rating).isEqualTo(Rating.LIKED)
        compose.onNodeWithText("Liked it").performClick()
        assertThat(state.recipe!!.rating).isNull()
    }

    /** Phase 8.17: a source's timer adds a chip only where the step's words name no time, and "You'll need" counts it. */
    @Test fun aSourcesTimerAddsAChipWhereTheWordsNameNone() {
        val steps = listOf(
            Step("s1", "Simmer until the lentils fall apart.", timerSeconds = 20 * 60),
            Step("s2", "Fry the onion for 8 minutes.", timerSeconds = 10 * 60),
        )
        val recipe = curry.copy(steps = steps)
        val content = CookingViewModel.build(recipe, 4.0, UnitSystem.METRIC)
        assertThat(content.steps.map { it.sourceTimerMs }).containsExactly(20 * 60_000L, null).inOrder()
        assertThat(content.needed.map { it.durationMs }).containsExactly(20 * 60_000L, 8 * 60_000L).inOrder()

        val requests = mutableListOf<TimerRequest>()
        compose.setContent {
            ForkbookTheme {
                CookingScreen(base.copy(recipe = recipe, content = content), CookingActions(onTimer = { requests += it }), ringProblem = null, fixedNow = 0L)
            }
        }
        compose.onNodeWithText("Start").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("20 min").performClick()
        assertThat(requests.single()).isEqualTo(TimerRequest("Step 1", 0, 20 * 60_000L))
    }

    /** 8.7: from the first frame, Back and a moving line while the steps are worked out, never a blank screen. */
    @Test fun whileLoadingBackWorks() {
        var back = false
        compose.setContent { ForkbookTheme { CookingScreen(CookingUiState(), CookingActions(onBack = { back = true }), ringProblem = null) } }
        compose.onNodeWithContentDescription("Getting the recipe ready…").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        assertThat(back).isTrue()
    }

    @Test fun aTemporaryUnitSaysSoAndATapGoesBack() {
        var state by mutableStateOf(base.copy(units = UnitSystem.US))
        compose.setContent {
            ForkbookTheme { CookingScreen(state, CookingActions(onUnits = { state = state.copy(units = it ?: state.defaultUnits) }), ringProblem = null) }
        }
        compose.onNodeWithText("US · this recipe only").performClick()
        compose.waitForIdle()
        assertThat(state.units).isEqualTo(UnitSystem.METRIC)
        compose.onNodeWithText("US · this recipe only").assertDoesNotExist()
    }

    @Test fun theTrayCarriesEveryControlAndARingingTimerStops() {
        var removed: String? = null
        var paused: String? = null
        val timers = listOf(
            KitchenTimer("ring", "Rest", durationMs = 60_000L, endsAt = 0L, state = TimerState.RINGING),
            KitchenTimer("run", "Bake", durationMs = 60_000L, endsAt = 754_000L),
        )
        compose.setContent {
            ForkbookTheme {
                TimerTray(timers, TimerActions(onPause = { paused = it }, onRemove = { removed = it }), null, {}, fixedNow = 0L)
            }
        }
        compose.onNodeWithText("Time's up").assertIsDisplayed()
        compose.onNodeWithText("12:34").assertIsDisplayed()
        compose.onNodeWithText("Stop").performClick()
        assertThat(removed).isEqualTo("ring")
        compose.onNodeWithContentDescription("Pause Bake").performClick()
        assertThat(paused).isEqualTo("run")
    }
}
