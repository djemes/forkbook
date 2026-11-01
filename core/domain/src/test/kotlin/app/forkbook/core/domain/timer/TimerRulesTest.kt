package app.forkbook.core.domain.timer

import app.forkbook.core.model.KitchenTimer
import app.forkbook.core.model.TimerState
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TimerRulesTest {

    private val running = TimerRules.start("t", "Bake", "r", 2, 60_000L, now = 1_000L)

    @Test fun startCountsFromNow() {
        assertThat(running.endsAt).isEqualTo(61_000L)
        assertThat(running.state).isEqualTo(TimerState.RUNNING)
    }

    @Test fun pauseKeepsTheTimeLeftAndResumeUsesIt() {
        val paused = TimerRules.pause(running, now = 21_000L)
        assertThat(paused.state).isEqualTo(TimerState.PAUSED)
        assertThat(paused.remainingMs).isEqualTo(40_000L)
        assertThat(paused.endsAt).isNull()
        assertThat(TimerRules.timeLeft(paused, now = 999_999L)).isEqualTo(40_000L)

        val resumed = TimerRules.resume(paused, now = 100_000L)
        assertThat(resumed.state).isEqualTo(TimerState.RUNNING)
        assertThat(resumed.endsAt).isEqualTo(140_000L)
        assertThat(resumed.remainingMs).isNull()
    }

    @Test fun addMinuteInEveryState() {
        assertThat(TimerRules.addMinute(running, now = 2_000L).endsAt).isEqualTo(121_000L)
        val paused = TimerRules.pause(running, now = 1_000L)
        assertThat(TimerRules.addMinute(paused, now = 2_000L).remainingMs).isEqualTo(120_000L)
        val ringing = TimerRules.ring(running, now = 61_000L)
        val again = TimerRules.addMinute(ringing, now = 62_000L)
        assertThat(again.state).isEqualTo(TimerState.RUNNING)
        assertThat(again.endsAt).isEqualTo(122_000L)
    }

    @Test fun ringsOnlyWhenRunningAndDue() {
        assertThat(TimerRules.ring(running, now = 61_000L).state).isEqualTo(TimerState.RINGING)
        assertThat(TimerRules.ring(running, now = 60_999L)).isEqualTo(running)
        val paused = TimerRules.pause(running, now = 1_000L)
        assertThat(TimerRules.ring(paused, now = 999_999L)).isEqualTo(paused)
    }

    @Test fun actionsThatDontApplyChangeNothing() {
        assertThat(TimerRules.resume(running, now = 5L)).isEqualTo(running)
        val ringing = TimerRules.ring(running, now = 61_000L)
        assertThat(TimerRules.pause(ringing, now = 62_000L)).isEqualTo(ringing)
        assertThat(TimerRules.quiet(running)).isEqualTo(running)
    }

    @Test fun ringingGoesQuietAndKeepsItsEndTime() {
        val done = TimerRules.quiet(TimerRules.ring(running, now = 61_000L))
        assertThat(done.state).isEqualTo(TimerState.DONE)
        assertThat(done.endsAt).isEqualTo(61_000L)
    }

    @Test fun afterRestartEndedTimersAreFinishedAndTheRestStay() {
        val ended = TimerRules.afterRestart(running, now = 90_000L)
        assertThat(ended.state).isEqualTo(TimerState.DONE)
        assertThat(ended.endsAt).isEqualTo(61_000L)
        assertThat(TimerRules.afterRestart(running, now = 2_000L)).isEqualTo(running)
        val paused = TimerRules.pause(running, now = 1_000L)
        assertThat(TimerRules.afterRestart(paused, now = 999_999L)).isEqualTo(paused)
        assertThat(TimerRules.afterRestart(TimerRules.ring(running, now = 61_000L), now = 90_000L).state).isEqualTo(TimerState.DONE)
    }

    @Test fun timeLeftIsNeverNegative() {
        assertThat(TimerRules.timeLeft(running, now = 999_999L)).isEqualTo(0L)
    }

    @Test fun trayShowsWhatNeedsAHandFirst() {
        fun timer(id: String, state: TimerState, endsAt: Long?) = KitchenTimer(id, id, durationMs = 1, endsAt = endsAt, state = state)
        val sorted = TimerRules.trayOrder(
            listOf(
                timer("done", TimerState.DONE, 1),
                timer("later", TimerState.RUNNING, 9_000),
                timer("paused", TimerState.PAUSED, null),
                timer("soon", TimerState.RUNNING, 5_000),
                timer("ring", TimerState.RINGING, 2),
            ),
        )
        assertThat(sorted.map { it.id }).containsExactly("ring", "soon", "later", "paused", "done").inOrder()
    }
}
