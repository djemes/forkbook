package app.forkbook.core.data

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.notify.Channel
import app.forkbook.core.data.notify.Notifier
import app.forkbook.core.data.timer.TimerAlarms
import app.forkbook.core.data.timer.TimerEngine
import app.forkbook.core.data.timer.TimerNotifications
import app.forkbook.core.domain.timer.TimerRules
import app.forkbook.core.model.KitchenTimer
import app.forkbook.core.model.TimerState
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager

/** State transitions with the real database, AlarmManager and NotificationManager (Robolectric's). */
@RunWith(AndroidJUnit4::class)
class TimerEngineTest {
    private val t = TestDb()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val engine = TimerEngine(t.db, TimerAlarms(context), TimerNotifications(context, Notifier(context), t.settings)) { t.now }
    private val alarms = shadowOf(context.getSystemService(AlarmManager::class.java))
    private val notifications = shadowOf(context.getSystemService(NotificationManager::class.java))

    @Before fun setUp() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        Channel.createAll(context)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    @After fun close() {
        ShadowAlarmManager.reset()
        t.close()
    }

    private suspend fun timer(id: String): KitchenTimer? = engine.timers.first().firstOrNull { it.id == id }

    private fun posted(id: String): Notification? = notifications.activeNotifications.firstOrNull { it.tag == id }?.notification

    private fun Notification.insistent() = flags and Notification.FLAG_INSISTENT != 0

    @Test fun startStoresTheTimerSetsItsAlarmAndCountsDown() = runTest {
        val timer = engine.start("Bake", "r", 2, 60_000L)
        assertThat(timer(timer.id)!!.endsAt).isEqualTo(t.now + 60_000L)
        assertThat(alarms.nextScheduledAlarm).isNotNull()
        val notification = posted(timer.id)!!
        assertThat(notification.channelId).isEqualTo(Channel.TIMER_COUNTDOWN.id)
        assertThat(notification.flags and Notification.FLAG_ONGOING_EVENT).isNotEqualTo(0)
        assertThat(notification.`when`).isEqualTo(t.now + 60_000L)
    }

    @Test fun whenTheAlarmFiresItRingsInsistentlyOnTheAlarmChannel() = runTest {
        val timer = engine.start("Bake", null, null, 60_000L)
        t.now += 60_000L
        engine.alarmFired(timer.id)
        assertThat(timer(timer.id)!!.state).isEqualTo(TimerState.RINGING)
        val notification = posted(timer.id)!!
        assertThat(notification.channelId).isEqualTo(Channel.TIMER_ALARMS.id)
        assertThat(notification.insistent()).isTrue()
        assertThat(notification.actions.map { it.title.toString() }).containsExactly("Stop", "+1 min").inOrder()
        assertThat(notification.category).isEqualTo(Notification.CATEGORY_ALARM)
    }

    @Test fun aStaleAlarmDoesNothing() = runTest {
        val timer = engine.start("Bake", null, null, 60_000L)
        engine.pause(timer.id)
        t.now += 60_000L
        engine.alarmFired(timer.id)
        assertThat(timer(timer.id)!!.state).isEqualTo(TimerState.PAUSED)
    }

    @Test fun anAlarmForADeletedTimerDoesNothing() = runTest {
        engine.alarmFired("gone")
        assertThat(engine.timers.first()).isEmpty()
    }

    @Test fun pauseCancelsTheAlarmAndResumeSetsANewOne() = runTest {
        val timer = engine.start("Bake", null, null, 60_000L)
        t.now += 10_000L
        engine.pause(timer.id)
        assertThat(alarms.scheduledAlarms).isEmpty()
        assertThat(posted(timer.id)!!.flags and Notification.FLAG_ONGOING_EVENT).isNotEqualTo(0)

        t.now += 100_000L
        engine.resume(timer.id)
        assertThat(alarms.scheduledAlarms).hasSize(1)
        assertThat(timer(timer.id)!!.endsAt).isEqualTo(t.now + 50_000L)
    }

    @Test fun addMinuteToARingingTimerSilencesItAndRunsAgain() = runTest {
        val timer = engine.start("Bake", null, null, 60_000L)
        t.now += 60_000L
        engine.alarmFired(timer.id)
        engine.addMinute(timer.id)
        val after = timer(timer.id)!!
        assertThat(after.state).isEqualTo(TimerState.RUNNING)
        assertThat(after.endsAt).isEqualTo(t.now + 60_000L)
        assertThat(posted(timer.id)!!.insistent()).isFalse()
        assertThat(alarms.scheduledAlarms).hasSize(1)
    }

    @Test fun removeClearsTheRowAlarmsAndNotification() = runTest {
        val timer = engine.start("Bake", null, null, 60_000L)
        t.now += 60_000L
        engine.alarmFired(timer.id)
        engine.remove(timer.id)
        assertThat(engine.timers.first()).isEmpty()
        assertThat(posted(timer.id)).isNull()
        assertThat(alarms.scheduledAlarms).isEmpty()
    }

    @Test fun twoTimersEndingTogetherBothRingAndStoppingOneRealertsTheOther() = runTest {
        val first = engine.start("Bake", null, null, 60_000L)
        val second = engine.start("Rest", null, null, 60_000L)
        t.now += 60_000L
        engine.alarmFired(first.id)
        engine.alarmFired(second.id)
        assertThat(timer(first.id)!!.state).isEqualTo(TimerState.RINGING)
        assertThat(timer(second.id)!!.state).isEqualTo(TimerState.RINGING)

        val before = posted(second.id)
        engine.remove(first.id)
        assertThat(posted(first.id)).isNull()
        val after = posted(second.id)!!
        assertThat(after.insistent()).isTrue()
        assertThat(after).isNotSameInstanceAs(before)
    }

    @Test fun ringingEndsQuietlyAfterTheLimit() = runTest {
        val timer = engine.start("Bake", "r", null, 60_000L)
        t.now += 60_000L
        engine.alarmFired(timer.id)
        val ended = t.now
        t.now += TimerRules.RING_LIMIT_MS
        engine.ringOut(timer.id)
        val after = timer(timer.id)!!
        assertThat(after.state).isEqualTo(TimerState.DONE)
        assertThat(after.endsAt).isEqualTo(ended)
        val notification = posted(timer.id)!!
        assertThat(notification.channelId).isEqualTo(Channel.TIMER_COUNTDOWN.id)
        assertThat(notification.insistent()).isFalse()
        assertThat(notification.`when`).isEqualTo(ended)
    }

    @Test fun aRestartReschedulesWhatsStillRunningAndFinishesWhatEnded() = runTest {
        val long = engine.start("Roast", null, null, 3_600_000L)
        val short = engine.start("Bake", null, null, 60_000L)
        val paused = engine.start("Rest", null, null, 60_000L)
        engine.pause(paused.id)
        context.getSystemService(NotificationManager::class.java).cancelAll()
        for (alarm in alarms.scheduledAlarms.toList()) context.getSystemService(AlarmManager::class.java).cancel(alarm.operation!!)

        t.now += 120_000L
        engine.recover(restarted = true)

        assertThat(timer(short.id)!!.state).isEqualTo(TimerState.DONE)
        assertThat(timer(long.id)!!.state).isEqualTo(TimerState.RUNNING)
        assertThat(timer(paused.id)!!.state).isEqualTo(TimerState.PAUSED)
        assertThat(alarms.scheduledAlarms).hasSize(1)
        assertThat(posted(short.id)!!.channelId).isEqualTo(Channel.TIMER_COUNTDOWN.id)
        assertThat(posted(long.id)).isNotNull()
        assertThat(posted(paused.id)).isNotNull()
    }

    @Test fun aRestartSettlesWhatWasRinging() = runTest {
        val timer = engine.start("Bake", null, null, 60_000L)
        t.now += 60_000L
        engine.alarmFired(timer.id)
        t.now += 1_000L
        engine.recover(restarted = true)
        assertThat(timer(timer.id)!!.state).isEqualTo(TimerState.DONE)
    }

    @Test fun recoveryWithoutARestartLeavesWhatsRinging() = runTest {
        val timer = engine.start("Bake", null, null, 60_000L)
        t.now += 60_000L
        engine.alarmFired(timer.id)
        engine.recover(restarted = false)
        assertThat(timer(timer.id)!!.state).isEqualTo(TimerState.RINGING)
    }

    /** The process starts because the alarm fired: recovery running at that moment must not take the ring away. */
    @Test fun aTimerJustPastItsEndIsLeftForItsAlarm() = runTest {
        val timer = engine.start("Bake", null, null, 60_000L)
        t.now += 61_000L
        engine.recover(restarted = false)
        assertThat(timer(timer.id)!!.state).isEqualTo(TimerState.RUNNING)
        engine.alarmFired(timer.id)
        assertThat(timer(timer.id)!!.state).isEqualTo(TimerState.RINGING)
    }

    /** Android 12 with the access off, or the play flavor: it rings, and possibly late. */
    @Test fun withoutExactAlarmsTheTimerStillRings() = runTest {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        val timerAlarms = TimerAlarms(context)
        assertThat(timerAlarms.canRingOnTime()).isFalse()
        val timer = TimerEngine(t.db, timerAlarms, TimerNotifications(context, Notifier(context), t.settings)) { t.now }.start("Bake", null, null, 60_000L)
        assertThat(alarms.scheduledAlarms).hasSize(1)
        assertThat(context.getSystemService(AlarmManager::class.java).nextAlarmClock).isNull()
        assertThat(timer(timer.id)!!.state).isEqualTo(TimerState.RUNNING)
    }

    @Test fun undoPutsACancelledTimerBack() = runTest {
        val timer = engine.start("Bake", "r", 2, 60_000L)
        engine.remove(timer.id)
        assertThat(timer(timer.id)).isNull()
        engine.restore(timer)
        assertThat(timer(timer.id)).isEqualTo(timer)
        assertThat(alarms.nextScheduledAlarm).isNotNull()
        assertThat(posted(timer.id)!!.channelId).isEqualTo(Channel.TIMER_COUNTDOWN.id)
    }

    @Test fun undoKeepsAPausedTimerPausedWithNoAlarm() = runTest {
        val running = engine.start("Bake", null, null, 60_000L)
        engine.pause(running.id)
        val paused = timer(running.id)!!
        engine.remove(paused.id)
        engine.restore(paused)
        assertThat(timer(paused.id)!!.state).isEqualTo(TimerState.PAUSED)
        assertThat(alarms.nextScheduledAlarm).isNull()
    }

    @Test fun withTheCountdownSwitchOffATimerShowsNothingAndStillRings() = runTest {
        t.settings.update { it.copy(notifications = it.notifications.copy(timerCountdownEnabled = false)) }
        val timer = engine.start("Bake", null, null, 60_000L)
        assertThat(posted(timer.id)).isNull()
        assertThat(alarms.nextScheduledAlarm).isNotNull()
        t.now += 60_000L
        engine.alarmFired(timer.id)
        assertThat(posted(timer.id)!!.channelId).isEqualTo(Channel.TIMER_ALARMS.id)
    }

    @Test fun theCountdownFollowsTheSwitchOnARunningTimer() = runTest {
        val timer = engine.start("Bake", null, null, 60_000L)
        t.settings.update { it.copy(notifications = it.notifications.copy(timerCountdownEnabled = false)) }
        engine.recover(restarted = false)
        assertThat(posted(timer.id)).isNull()
        t.settings.update { it.copy(notifications = it.notifications.copy(timerCountdownEnabled = true)) }
        engine.recover(restarted = false)
        assertThat(posted(timer.id)!!.channelId).isEqualTo(Channel.TIMER_COUNTDOWN.id)
    }

    @Test fun comingBackToTheAppLeavesARingingTimerRinging() = runTest {
        val timer = engine.start("Bake", null, null, 60_000L)
        t.now += 60_000L
        engine.alarmFired(timer.id)
        engine.recover(restarted = false)
        assertThat(timer(timer.id)!!.state).isEqualTo(TimerState.RINGING)
        assertThat(posted(timer.id)!!.insistent()).isTrue()
    }

    @Test fun withoutNotificationPermissionTheTimerStillRuns() = runTest {
        shadowOf(context).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val timer = engine.start("Bake", null, null, 60_000L)
        assertThat(posted(timer.id)).isNull()
        t.now += 60_000L
        engine.alarmFired(timer.id)
        assertThat(timer(timer.id)!!.state).isEqualTo(TimerState.RINGING)
    }
}
