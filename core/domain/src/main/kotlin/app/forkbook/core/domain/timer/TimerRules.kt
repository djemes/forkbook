package app.forkbook.core.domain.timer

import app.forkbook.core.model.KitchenTimer
import app.forkbook.core.model.TimerState

/**
 * What each action does to a timer (CK-5). Pure, so every path is unit tested; the engine only stores
 * the result and tells Android about it. An action that doesn't apply returns the timer unchanged.
 */
object TimerRules {

    /** +1 min. */
    const val EXTRA_MS = 60_000L

    /** A timer rings this long, then goes quiet: nobody may be home to stop it. */
    const val RING_LIMIT_MS = 5 * 60_000L

    fun start(id: String, label: String, recipeId: String?, stepIndex: Int?, durationMs: Long, now: Long) =
        KitchenTimer(id, label, recipeId, stepIndex, durationMs, endsAt = now + durationMs)

    fun pause(t: KitchenTimer, now: Long): KitchenTimer {
        if (t.state != TimerState.RUNNING) return t
        return t.copy(state = TimerState.PAUSED, remainingMs = timeLeft(t, now), endsAt = null)
    }

    fun resume(t: KitchenTimer, now: Long): KitchenTimer {
        if (t.state != TimerState.PAUSED) return t
        return t.copy(state = TimerState.RUNNING, endsAt = now + (t.remainingMs ?: 0L), remainingMs = null)
    }

    /** A finished timer starts again with one minute: "not done yet". */
    fun addMinute(t: KitchenTimer, now: Long): KitchenTimer = when (t.state) {
        TimerState.RUNNING -> t.copy(endsAt = (t.endsAt ?: now) + EXTRA_MS)
        TimerState.PAUSED -> t.copy(remainingMs = (t.remainingMs ?: 0L) + EXTRA_MS)
        TimerState.RINGING, TimerState.DONE -> t.copy(state = TimerState.RUNNING, endsAt = now + EXTRA_MS, remainingMs = null)
    }

    /** The alarm went off. Pausing or adding time cancels the alarm, so a stale one finds nothing due. */
    fun ring(t: KitchenTimer, now: Long): KitchenTimer {
        val endsAt = t.endsAt
        if (t.state != TimerState.RUNNING || endsAt == null || endsAt > now) return t
        return t.copy(state = TimerState.RINGING)
    }

    /** Rang out with nobody stopping it. It stays in the tray as "finished at 18:42". */
    fun quiet(t: KitchenTimer): KitchenTimer = if (t.state == TimerState.RINGING) t.copy(state = TimerState.DONE) else t

    /**
     * After a restart, or when the app finds alarms it can't trust. Whatever ended while the phone was off
     * is shown as finished rather than ringing at an arbitrary later moment. Paused timers stay paused.
     */
    fun afterRestart(t: KitchenTimer, now: Long): KitchenTimer {
        val endsAt = t.endsAt
        return when {
            t.state == TimerState.RINGING -> t.copy(state = TimerState.DONE)
            t.state == TimerState.RUNNING && endsAt != null && endsAt <= now -> t.copy(state = TimerState.DONE)
            else -> t
        }
    }

    /** Time left, never negative. Zero once it's ringing or done. */
    fun timeLeft(t: KitchenTimer, now: Long): Long = when (t.state) {
        TimerState.RUNNING -> ((t.endsAt ?: now) - now).coerceAtLeast(0L)
        TimerState.PAUSED -> t.remainingMs ?: 0L
        TimerState.RINGING, TimerState.DONE -> 0L
    }

    /** Next to end first, then paused, with what's ringing on top: that's what needs a hand. */
    fun trayOrder(timers: List<KitchenTimer>): List<KitchenTimer> = timers.sortedWith(
        compareBy<KitchenTimer>({ rank(it.state) }, { it.endsAt ?: Long.MAX_VALUE }, { it.id }),
    )

    private fun rank(state: TimerState): Int = when (state) {
        TimerState.RINGING -> 0
        TimerState.RUNNING -> 1
        TimerState.PAUSED -> 2
        TimerState.DONE -> 3
    }
}
