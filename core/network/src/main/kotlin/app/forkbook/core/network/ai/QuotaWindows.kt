package app.forkbook.core.network.ai

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** When service quota windows end, as in Forkcast. */
object QuotaWindows {
    val PACIFIC: ZoneId = ZoneId.of("America/Los_Angeles")

    /** Gemini daily quotas reset at midnight Pacific. */
    fun nextMidnightPacific(now: Instant): Instant {
        val today = now.atZone(PACIFIC).toLocalDate()
        return today.plusDays(1).atStartOfDay(PACIFIC).toInstant()
    }

    /** The Pacific calendar day [now] falls in, for "Used today" counters on Gemini services. */
    fun pacificDay(now: Instant): LocalDate = now.atZone(PACIFIC).toLocalDate()

    /** Default pause after a short-window 429 with no Retry-After. */
    const val SHORT_COOLDOWN_MS = 60_000L

    /** A daily limit with no reset time given (not Gemini): try again in an hour. */
    const val UNKNOWN_RESET_MS = 60 * 60_000L
}
