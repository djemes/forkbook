package app.forkbook.core.data.timer

import app.forkbook.core.data.Clock
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.db.KitchenTimerEntity
import app.forkbook.core.domain.timer.TimerRules
import app.forkbook.core.model.KitchenTimer
import app.forkbook.core.model.TimerState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Kitchen timers with no foreground service (NFR-5): `kitchen_timer` rows are the truth, Android's alarm wakes the
 * app when one ends, and notifications carry the countdown and the sound (planning/ARCHITECTURE.md §8).
 */
@Singleton
class TimerEngine @Inject constructor(
    db: ForkbookDatabase,
    private val alarms: TimerAlarms,
    private val notifications: TimerNotifications,
    private val clock: Clock,
) {
    private val dao = db.timerDao()

    /** Receivers and screens can act at the same moment; one at a time keeps a row and its alarm in step. */
    private val lock = Mutex()

    /** Every timer, in tray order. */
    val timers: Flow<List<KitchenTimer>> = dao.observe().map { rows -> TimerRules.trayOrder(rows.map { it.toModel() }) }

    fun canRingOnTime(): Boolean = alarms.canRingOnTime()

    suspend fun start(label: String, recipeId: String?, stepIndex: Int?, durationMs: Long): KitchenTimer = lock.withLock {
        val timer = TimerRules.start(UUID.randomUUID().toString(), label, recipeId, stepIndex, durationMs, clock.now())
        dao.upsert(timer.toEntity())
        alarms.set(timer)
        notifications.countdown(timer, titleOf(timer))
        timer
    }

    suspend fun pause(id: String) = change(id) { TimerRules.pause(it, clock.now()) }

    suspend fun resume(id: String) = change(id) { TimerRules.resume(it, clock.now()) }

    suspend fun addMinute(id: String) = change(id) { TimerRules.addMinute(it, clock.now()) }

    /** Cancel, Stop and clearing a finished timer are one action: the timer is gone. */
    suspend fun remove(id: String) = lock.withLock {
        dao.delete(id)
        alarms.cancel(id)
        notifications.cancel(id)
        alertNextRinging()
    }

    /** Android's alarm went off. Runs from a receiver, with the app possibly dead until a moment ago. */
    suspend fun alarmFired(id: String) = lock.withLock {
        val before = timer(id) ?: return@withLock
        val after = TimerRules.ring(before, clock.now())
        if (after == before) return@withLock
        dao.upsert(after.toEntity())
        alarms.setRingOut(id, clock.now() + TimerRules.RING_LIMIT_MS)
        notifications.ringing(after, titleOf(after))
    }

    suspend fun ringOut(id: String) = lock.withLock {
        val before = timer(id) ?: return@withLock
        val after = TimerRules.quiet(before)
        if (after == before) return@withLock
        dao.upsert(after.toEntity())
        notifications.finished(after, titleOf(after))
        alertNextRinging()
    }

    /**
     * Puts Android back in step with the rows: alarms and notifications are gone after a restart, and alarms after
     * a force stop. [restarted] also settles what was ringing, because that sound stopped with the phone.
     * A timer less than [ALARM_GRACE_MS] past its end may just be about to be delivered, so its alarm decides.
     */
    suspend fun recover(restarted: Boolean) = lock.withLock {
        val now = clock.now()
        for (row in dao.all()) {
            val timer = row.toModel()
            val overdue = timer.state == TimerState.RUNNING && now - (timer.endsAt ?: now) >= ALARM_GRACE_MS
            val after = if (overdue || (restarted && timer.state == TimerState.RINGING)) TimerRules.afterRestart(timer, now) else timer
            if (after != timer) dao.upsert(after.toEntity())
            when (after.state) {
                TimerState.RUNNING -> {
                    alarms.set(after)
                    notifications.countdown(after, titleOf(after))
                }
                TimerState.PAUSED -> notifications.countdown(after, titleOf(after))
                TimerState.DONE -> if (after != timer) notifications.finished(after, titleOf(after))
                TimerState.RINGING -> Unit
            }
        }
    }

    private suspend fun change(id: String, rule: (KitchenTimer) -> KitchenTimer) = lock.withLock {
        val before = timer(id) ?: return@withLock
        val after = rule(before)
        if (after == before) return@withLock
        dao.upsert(after.toEntity())
        alarms.cancel(id)
        if (after.state == TimerState.RUNNING) alarms.set(after)
        // Cancelled first when it was ringing: the sound must stop, not wait for the update.
        if (before.state == TimerState.RINGING) notifications.cancel(id)
        notifications.countdown(after, titleOf(after))
        alertNextRinging()
    }

    /** Android plays one notification's sound at a time, so stopping one leaves any other ringing timer silent. */
    private suspend fun alertNextRinging() {
        val next = dao.all().firstOrNull { it.state == TimerState.RINGING }?.toModel() ?: return
        notifications.ringing(next, titleOf(next))
    }

    private suspend fun timer(id: String): KitchenTimer? = dao.timer(id)?.toModel()

    private suspend fun titleOf(timer: KitchenTimer): String? = timer.recipeId?.let { dao.recipeTitle(it) }

    private companion object {
        const val ALARM_GRACE_MS = 30_000L
    }
}

internal fun KitchenTimerEntity.toModel() = KitchenTimer(id, label, recipeId, stepIndex, durationMs, endsAt, remainingMs, state)

internal fun KitchenTimer.toEntity() = KitchenTimerEntity(id, label, recipeId, stepIndex, durationMs, endsAt, remainingMs, state)
