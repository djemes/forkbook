package app.forkbook.core.domain

import java.time.Duration
import java.time.Instant

/**
 * The "Time for a backup" card on the Library, Forkcast's `BackupReminder`: due once [days] have passed since the last
 * backup (or, before any, since Forkbook was first opened on this phone) and since the card was last dismissed.
 */
object BackupReminder {
    const val DAYS = 14

    fun due(lastBackup: Instant?, firstSeen: Instant?, dismissedAt: Instant?, now: Instant, days: Int = DAYS): Boolean {
        val since = listOfNotNull(lastBackup ?: firstSeen, dismissedAt).maxOrNull() ?: return false
        return Duration.between(since, now) >= Duration.ofDays(days.toLong())
    }
}
