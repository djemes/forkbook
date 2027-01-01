package app.forkbook.core.data.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.annotation.StringRes
import app.forkbook.core.data.R

/** One Android channel per notification kind (SET-9), so each can be tuned in system settings. */
enum class Channel(val id: String, @StringRes val title: Int, val importance: Int) {
    /** Rings on the alarm stream, so it works on silent and through Do Not Disturb when the user allows alarms. */
    TIMER_ALARMS("timer_alarms", R.string.channel_timer_alarms, NotificationManager.IMPORTANCE_HIGH),

    /** The countdown: quiet, the system draws it. */
    TIMER_COUNTDOWN("timer_countdown", R.string.channel_timer_countdown, NotificationManager.IMPORTANCE_LOW),

    /** An import is ready, or needs a hand. */
    IMPORTS("imports", R.string.channel_imports, NotificationManager.IMPORTANCE_DEFAULT),

    /**
     * An automatic backup didn't run. Silent: backups run around 3:00 and Forkbook has no quiet hours, where Forkcast's
     * channel makes a sound outside its quiet hours.
     */
    BACKUP_FAILED("backup_failed", R.string.channel_backup_failed, NotificationManager.IMPORTANCE_LOW),

    /** A newer version is out (SET-7, github build): quiet, once per version, as Forkcast's. */
    UPDATES("updates", R.string.channel_updates, NotificationManager.IMPORTANCE_LOW),

    /** The meal plan's reminders (SET-9, Phase 10.3): at a time the user picked, so they may sound. */
    PLANNING("planning", R.string.channel_planning, NotificationManager.IMPORTANCE_DEFAULT),
    ;

    companion object {
        private val BUZZ = longArrayOf(0, 500, 300, 500, 300, 500)

        fun createAll(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannels(
                entries.map { channel ->
                    NotificationChannel(channel.id, context.getString(channel.title), channel.importance).apply {
                        if (channel == TIMER_ALARMS) ringsAsAlarm()
                    }
                },
            )
        }

        private fun NotificationChannel.ringsAsAlarm() {
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), attributes)
            enableVibration(true)
            vibrationPattern = BUZZ
        }
    }
}

/** The intent extra naming what a notification opens, read by MainActivity. */
object OpenExtra {
    const val NAME = "app.forkbook.OPEN"

    fun cooking(recipeId: String, step: Int) = "cook:$recipeId:$step"

    fun imports(jobId: String) = "import:$jobId"

    fun review(jobId: String) = "review:$jobId"

    /** A recipe file another app opened or shared, kept under this name (IMP-14). */
    fun recipeFile(name: String) = "recipe-file:$name"

    /** Settings › AI services, where a rejected key is fixed. */
    fun aiSettings() = AI_SETTINGS

    const val AI_SETTINGS = "ai_settings"

    /** Settings › Backup & data, where a backup problem is fixed. */
    const val BACKUP = "backup"

    /** Settings › Updates, from "Forkbook X is available". */
    const val UPDATES = "updates"

    /** Long-press shortcuts (res/xml/shortcuts.xml names these values). */
    const val ADD_LINK = "link"
    const val SEARCH = "search"
    const val IMPORTS = "imports"
    const val PLAN = "plan"
}
