package app.forkbook.core.domain.plan

/** When the plan's reminders fire (SET-9), from Forkcast's `NotificationRules`. Times are minutes after midnight. */
object ReminderRules {
    private const val MINUTES_PER_DAY = 24 * 60

    /** A late run, with the phone asleep, still delivers this long after; an older reminder is skipped, not hours late. */
    const val WINDOW_MINUTES = 45

    /** Minutes until the next reminder after [now], tomorrow's first one included. Null when there are none. */
    fun minutesUntilNext(now: Int, reminders: Collection<Int>): Int? =
        reminders.minOfOrNull { if (it > now) it - now else it + MINUTES_PER_DAY - now }

    fun isDue(now: Int, reminder: Int): Boolean = now >= reminder && now - reminder <= WINDOW_MINUTES
}
