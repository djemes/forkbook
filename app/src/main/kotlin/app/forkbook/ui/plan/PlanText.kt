package app.forkbook.ui.plan

import android.content.res.Resources
import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.forkbook.R
import app.forkbook.core.domain.UnitConversions
import app.forkbook.core.domain.plan.DayTotal
import app.forkbook.core.domain.plan.MealRoom
import app.forkbook.core.domain.plan.PlanWeeks
import app.forkbook.core.domain.plan.TotalKind
import app.forkbook.core.model.EnergyUnit
import app.forkbook.core.model.MealKind
import app.forkbook.core.model.MealNumbers
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.NutrientUnit
import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.WeekDays
import app.forkbook.ui.format.Formats
import app.forkbook.ui.nutrition.LocalEnergyUnit
import app.forkbook.ui.nutrition.NutrientText
import app.forkbook.ui.nutrition.amountText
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

/** "≈ 650 kcal · 38 g protein"; null when there's no number at all. */
@Composable
internal fun numbersText(numbers: MealNumbers): String? {
    val kcal = numbers.kcal ?: return null
    val energy = withTrust(NutrientKey.ENERGY_KCAL, kcal, numbers)
    return numbers.proteinG?.let { stringResource(R.string.library_row_nutrition, energy, withTrust(NutrientKey.PROTEIN_G, it, numbers)) } ?: energy
}

/** A lower bound says "at least", an estimate "≈": never by color alone. */
@Composable
private fun withTrust(key: NutrientKey, amount: Double, numbers: MealNumbers): String {
    val text = amountText(key, amount)
    return when {
        numbers.status == NutritionStatus.PARTIAL -> stringResource(R.string.nutrition_at_least, text)
        numbers.estimated -> stringResource(R.string.plan_about, text)
        else -> text
    }
}

/** A day's energy, against the daily budget when there is one: "≈ 1,450 of 2,000 kcal". */
@Composable
internal fun dayEnergyText(total: DayTotal, budgetKcal: Double?): String? {
    val kcal = total.kcal ?: return null
    val amount = if (budgetKcal == null) amountText(NutrientKey.ENERGY_KCAL, kcal) else energyNumber(kcal)
    val trusted = when (total.kind) {
        TotalKind.EXACT -> amount
        TotalKind.ESTIMATE -> stringResource(R.string.plan_about, amount)
        TotalKind.AT_LEAST -> stringResource(R.string.nutrition_at_least, amount)
    }
    return if (budgetKcal == null) trusted else stringResource(R.string.plan_of, trusted, amountText(NutrientKey.ENERGY_KCAL, budgetKcal))
}

@Composable
internal fun dayProteinText(total: DayTotal, proteinG: Double?): String? {
    val protein = total.proteinG ?: return null
    val locale = LocalConfiguration.current.locales[0]
    return if (proteinG == null) {
        stringResource(R.string.plan_protein, amountText(NutrientKey.PROTEIN_G, protein))
    } else {
        stringResource(R.string.plan_protein_of, NutrientText.number(protein, NutrientUnit.G, locale), amountText(NutrientKey.PROTEIN_G, proteinG))
    }
}

/** Energy without its unit, in kcal or kJ as the user reads it. */
@Composable
internal fun energyNumber(kcal: Double): String {
    val shown = if (LocalEnergyUnit.current == EnergyUnit.KJ) UnitConversions.kcalToKj(kcal) else kcal
    return NutrientText.number(shown, NutrientUnit.KCAL, LocalConfiguration.current.locales[0])
}

/** "Up to 600 kcal, at least 35 g protein"; null with no budget. */
@Composable
internal fun roomText(room: MealRoom): String? {
    val most = room.kcalMax?.let { stringResource(R.string.plan_room_kcal, amountText(NutrientKey.ENERGY_KCAL, it)) }
    val least = room.proteinMinG?.let { amountText(NutrientKey.PROTEIN_G, it) }
    return when {
        most != null && least != null -> stringResource(R.string.plan_room_both, most, least)
        most != null -> most
        least != null -> stringResource(R.string.plan_room_protein, least)
        else -> null
    }
}

/** "3 servings left". */
@Composable
internal fun leftText(servings: Double): String =
    pluralStringResource(R.plurals.plan_left, Formats.pluralCount(servings), Formats.number(servings, LocalConfiguration.current.locales[0]))

/** "Breakfast and snacks": the meals a total leaves out. */
@Composable
internal fun mealsList(kinds: List<MealKind>): String {
    val names = kinds.mapIndexed { i, kind -> stringResource(mealName(kind)).let { if (i == 0) it else it.lowercase(LocalConfiguration.current.locales[0]) } }
    return android.icu.text.ListFormatter.getInstance(LocalConfiguration.current.locales[0]).format(names)
}
