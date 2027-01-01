package app.forkbook.core.domain.plan

import app.forkbook.core.model.WeekDays
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale

/** Before any plan: what `LocalDate.EPOCH` says, which Android has only since 14 (API 34). */
val FIRST_DAY: LocalDate = LocalDate.ofEpochDay(0)

/** Weeks as the user's region counts them: from Sunday in the US and Brazil, from Monday in most of Europe. */
object PlanWeeks {
    fun firstDay(locale: Locale): DayOfWeek = WeekFields.of(locale).firstDayOfWeek

    fun start(date: LocalDate, locale: Locale): LocalDate = date.with(TemporalAdjusters.previousOrSame(firstDay(locale)))

    /** The days of the week in the region's order. */
    fun days(locale: Locale): List<DayOfWeek> = firstDay(locale).let { first -> (0L..6L).map { first.plus(it) } }

    /** [days] from first to last when they follow one another, as "Monday to Friday"; null when there's a gap or under three. */
    fun range(days: WeekDays, locale: Locale): Pair<DayOfWeek, DayOfWeek>? {
        val chosen = days.days
        if (chosen.size < SHORTEST_RANGE || chosen.size == DayOfWeek.entries.size) return null
        return days(locale).firstOrNull { start -> chosen.indices.all { start.plus(it.toLong()) in days } }?.let { it to it.plus(chosen.size - 1L) }
    }

    private const val SHORTEST_RANGE = 3
}
