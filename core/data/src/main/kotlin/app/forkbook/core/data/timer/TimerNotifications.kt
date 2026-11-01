package app.forkbook.core.data.timer

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.forkbook.core.data.R
import app.forkbook.core.data.notify.Channel
import app.forkbook.core.model.KitchenTimer
import app.forkbook.core.model.TimerState
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Posts the timer notifications (CK-5). Each timer has one notification, found by its id as the tag. */
@Singleton
class TimerNotifications @Inject constructor(@ApplicationContext private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    fun canPost(): Boolean =
        manager.areNotificationsEnabled() && (
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            )

    /**
     * The system counts this down with nothing of ours running. It's a Live Update where Android allows
     * (16+), in the plain style: a progress bar would need updates, and nothing runs to send them.
     */
    fun countdown(timer: KitchenTimer, recipeTitle: String?) {
        val running = timer.state == TimerState.RUNNING
        val builder = base(timer, Channel.TIMER_COUNTDOWN, recipeTitle)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .addAction(pauseOrResume(timer, running))
            .addAction(action(R.string.timer_add_minute, TimerReceiver.ACTION_ADD_MINUTE, timer))
            .addAction(action(R.string.timer_cancel, TimerReceiver.ACTION_CANCEL, timer))
        val endsAt = timer.endsAt
        if (running && endsAt != null) {
            builder.setWhen(endsAt).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true).setRequestPromotedOngoing(true)
        } else {
            builder.setShowWhen(false).setContentText(context.getString(R.string.timer_paused))
        }
        post(timer, builder.build())
    }

    /** Rings until stopped, or until [TimerEngine.ringOut]. The sound is the channel's, so nothing of ours has to stay alive. */
    fun ringing(timer: KitchenTimer, recipeTitle: String?) {
        val stop = TimerReceiver.pending(context, TimerReceiver.ACTION_CANCEL, timer.id)
        val notification = base(timer, Channel.TIMER_ALARMS, recipeTitle)
            .setContentText(context.getString(R.string.timer_up))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setDeleteIntent(stop)
            .addAction(NotificationCompat.Action(0, context.getString(R.string.timer_stop), stop))
            .addAction(action(R.string.timer_add_minute, TimerReceiver.ACTION_ADD_MINUTE, timer))
            .build()
        // INSISTENT loops the channel's sound and vibration.
        notification.flags = notification.flags or Notification.FLAG_INSISTENT
        // Cancelled first so this is a new alert, not a quiet update of the countdown.
        manager.cancel(timer.id, ID)
        post(timer, notification)
    }

    /** Rang out, or ended with the phone off: says so without sound. The header shows when. */
    fun finished(timer: KitchenTimer, recipeTitle: String?) {
        val notification = base(timer, Channel.TIMER_COUNTDOWN, recipeTitle)
            .setContentText(context.getString(R.string.timer_up))
            .setWhen(timer.endsAt ?: 0L)
            .setShowWhen(true)
            .setSilent(true)
            .setAutoCancel(true)
            .build()
        manager.cancel(timer.id, ID)
        post(timer, notification)
    }

    fun cancel(id: String) = manager.cancel(id, ID)

    private fun base(timer: KitchenTimer, channel: Channel, recipeTitle: String?) = NotificationCompat.Builder(context, channel.id)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(timer.label)
        .setSubText(recipeTitle)
        .setContentIntent(openIntent(context, timer))

    private fun pauseOrResume(timer: KitchenTimer, running: Boolean) =
        if (running) action(R.string.timer_pause, TimerReceiver.ACTION_PAUSE, timer) else action(R.string.timer_resume, TimerReceiver.ACTION_RESUME, timer)

    private fun action(title: Int, action: String, timer: KitchenTimer) =
        NotificationCompat.Action(0, context.getString(title), TimerReceiver.pending(context, action, timer.id))

    // canPost() checks POST_NOTIFICATIONS first; lint can't follow that across functions.
    @SuppressLint("MissingPermission")
    private fun post(timer: KitchenTimer, notification: Notification) {
        if (!canPost()) return
        try {
            manager.notify(timer.id, ID, notification)
        } catch (_: SecurityException) {
            // Permission revoked between the check and the post.
        }
    }

    companion object {
        /** Intent extra naming what to open: "cook:<recipeId>:<stepIndex>", read by MainActivity. */
        const val EXTRA_OPEN = "app.forkbook.OPEN"
        private const val ID = 1

        /** Opens cooking mode at the timer's step, or just the app when the timer has no recipe. */
        fun openIntent(context: Context, timer: KitchenTimer): PendingIntent? {
            val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                timer.recipeId?.let { putExtra(EXTRA_OPEN, "cook:$it:${timer.stepIndex ?: 0}") }
            } ?: return null
            return PendingIntent.getActivity(context, timer.id.hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
    }
}
