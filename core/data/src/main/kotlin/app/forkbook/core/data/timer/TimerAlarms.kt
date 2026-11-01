package app.forkbook.core.data.timer

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import app.forkbook.core.model.KitchenTimer
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Tells Android when a timer ends (planning/ARCHITECTURE.md §8). `setAlarmClock` leaves Doze and is never
 * deferred, where `setExactAndAllowWhileIdle` is rate-limited in Doze and could delay a second timer
 * ending close to the first. It also shows the phone's alarm icon while a timer runs.
 */
@Singleton
class TimerAlarms @Inject constructor(@ApplicationContext private val context: Context) {
    private val manager = context.getSystemService(AlarmManager::class.java)

    /** False only when the "Alarms & reminders" access is off (Android 12, or the `play` flavor). */
    fun canRingOnTime(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()

    fun set(timer: KitchenTimer) {
        val at = timer.endsAt ?: return
        val fire = TimerReceiver.pending(context, TimerReceiver.ACTION_END, timer.id)
        try {
            if (canRingOnTime()) {
                manager.setAlarmClock(AlarmManager.AlarmClockInfo(at, TimerNotifications.openIntent(context, timer)), fire)
            } else {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fire)
            }
        } catch (_: SecurityException) {
            // The access was turned off between the check and the call.
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fire)
        }
    }

    /** When a ringing timer goes quiet. Close enough is fine here, so it needs no special access. */
    fun setRingOut(id: String, at: Long) =
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, TimerReceiver.pending(context, TimerReceiver.ACTION_RING_OUT, id))

    fun cancel(id: String) {
        cancel(TimerReceiver.pending(context, TimerReceiver.ACTION_END, id))
        cancel(TimerReceiver.pending(context, TimerReceiver.ACTION_RING_OUT, id))
    }

    private fun cancel(intent: PendingIntent) {
        manager.cancel(intent)
        intent.cancel()
    }
}
