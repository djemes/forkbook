package app.forkbook.ui.plan

import android.content.res.Resources
import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import app.forkbook.R
import app.forkbook.core.domain.plan.PlanWeeks
import app.forkbook.core.model.MealKind
import app.forkbook.core.model.WeekDays
import app.forkbook.ui.format.Formats
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

// What a plan says: meals, days and numbers in the user's language and units (CLAUDE.md rule 7).

@StringRes
fun mealName(kind: MealKind): Int = when (kind) {
    MealKind.BREAKFAST -> R.string.meal_breakfast
    MealKind.LUNCH -> R.string.meal_lunch
    MealKind.DINNER -> R.string.meal_dinner
    MealKind.SNACK -> R.string.meal_snacks
}

object PlanDates {
    private fun format(date: LocalDate, skeleton: String, locale: Locale): String =
        DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale).format(date)

    /** "Jan 6", with the year only when it isn't this one (Forkcast's Weekly check-in). */
    fun short(date: LocalDate, today: LocalDate, locale: Locale): String = format(date, if (date.year == today.year) "MMMd" else "yMMMd", locale)

    /** "Wednesday, Jan 6", with a capital in languages that write weekdays without one. */
    fun heading(date: LocalDate, locale: Locale): String = format(date, "EEEEMMMd", locale).capitalized(locale)

    /** "Wed, Jan 6", for a column too narrow for "Segunda-feira". */
    fun headingShort(date: LocalDate, locale: Locale): String = format(date, "EEEMMMd", locale).capitalized(locale)

    /** [heading] inside a sentence: "Leftovers from Wednesday, Jan 6", "Sobras de quarta-feira, 6 de jan". */
    fun inSentence(date: LocalDate, locale: Locale): String = format(date, "EEEEMMMd", locale)

    /** "Wed 6". */
    fun chip(date: LocalDate, locale: Locale): String = format(date, "EEEd", locale).capitalized(locale)

    /** "Wednesday". */
    fun weekday(date: LocalDate, locale: Locale): String = date.dayOfWeek.getDisplayName(TextStyle.FULL_STANDALONE, locale)

    fun weekday(day: DayOfWeek, locale: Locale): String = day.getDisplayName(TextStyle.FULL_STANDALONE, locale)

    fun weekdayShort(day: DayOfWeek, locale: Locale): String = day.getDisplayName(TextStyle.SHORT_STANDALONE, locale).capitalized(locale)

    private fun String.capitalized(locale: Locale) = replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
}

@Composable
internal fun dayHeading(date: LocalDate, today: LocalDate): String {
    val locale = LocalConfiguration.current.locales[0]
    return if (date == today) stringResource(R.string.plan_today, PlanDates.short(date, today, locale)) else PlanDates.heading(date, locale)
}

/** "Every day", "Monday to Friday", or the days by name. */
@Composable
internal fun daysText(days: WeekDays): String {
    val locale = LocalConfiguration.current.locales[0]
    val range = PlanWeeks.range(days, locale)
    return when {
        days.isEmpty -> stringResource(R.string.plan_days_none)
        days == WeekDays.ALL -> stringResource(R.string.plan_days_every)
        range != null -> stringResource(R.string.plan_days_range, PlanDates.weekday(range.first, locale), PlanDates.weekday(range.second, locale))
        else -> PlanWeeks.days(locale).filter { it in days }.joinToString(", ") { PlanDates.weekdayShort(it, locale) }
    }
}

@Composable
internal fun servingsText(servings: Double): String = servingsText(LocalResources.current, servings, LocalConfiguration.current.locales[0])

internal fun servingsText(res: Resources, servings: Double, locale: Locale): String =
    res.getQuantityString(R.plurals.recipe_servings, Formats.pluralCount(servings), Formats.number(servings, locale))

/** "Breakfast and snacks": the meals a total leaves out. */
@Composable
internal fun mealsList(kinds: List<MealKind>): String {
    val names = kinds.mapIndexed { i, kind -> stringResource(mealName(kind)).let { if (i == 0) it else it.lowercase(LocalConfiguration.current.locales[0]) } }
    return android.icu.text.ListFormatter.getInstance(LocalConfiguration.current.locales[0]).format(names)
}
