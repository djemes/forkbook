package app.forkbook.core.data.notify

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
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
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Posts Forkbook's notifications (Forkcast's `Notifier`). Each is found by its [tag], an item's id. Tapping one opens the
 * app at [OpenExtra.NAME]. Where Forkcast has one permission check, this also asks about Android's switch for the app,
 * because cooking mode says when timers can't ring.
 */
@Singleton
open class Notifier @Inject constructor(@ApplicationContext private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    fun canPost(): Boolean =
        manager.areNotificationsEnabled() && (
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            )

    /** True while one of our activities is visible: no need to notify about what's on screen. */
    open fun appInForeground(): Boolean {
        val info = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(info)
        return info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }

    fun post(channel: Channel, tag: String, title: String, text: String, open: String?) {
        val notification = NotificationCompat.Builder(context, channel.id)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(openIntent(context, tag, open))
            .build()
        show(tag, notification)
    }

    /** A notification built by its owner, like a timer's. */
    // canPost() checks POST_NOTIFICATIONS first; lint can't follow that across functions.
    @SuppressLint("MissingPermission")
    fun show(tag: String, notification: Notification) {
        if (!canPost()) return
        try {
            manager.notify(tag, ID, notification)
        } catch (_: SecurityException) {
            // Permission revoked between the check and the post.
        }
    }

    fun cancel(tag: String) = manager.cancel(tag, ID)

    companion object {
        private const val ID = 1

        /** Opens the app at [open], a value of [OpenExtra], or just the app when it's null. */
        fun openIntent(context: Context, tag: String, open: String?): PendingIntent? {
            val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                if (open != null) putExtra(OpenExtra.NAME, open)
            } ?: return null
            return PendingIntent.getActivity(context, tag.hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
    }
}
