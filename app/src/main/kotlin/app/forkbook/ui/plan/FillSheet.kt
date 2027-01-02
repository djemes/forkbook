package app.forkbook.ui.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.domain.plan.BudgetFloor
import app.forkbook.core.domain.plan.OpenMeal
import app.forkbook.core.domain.plan.PlanDay
import app.forkbook.core.domain.plan.PlanMath
import app.forkbook.core.domain.plan.WeekFill
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.PlannedMeal
import app.forkbook.ui.nutrition.amountText
import app.forkbook.ui.recipe.CoverImage

/** What "Fill my week" can ask for. */
internal data class FillActions(
    val onTwice: (Boolean) -> Unit = {},
    val onAnother: (PlannedMeal) -> Unit = {},
    val onAgain: () -> Unit = {},
    val onUse: (WeekFill) -> Unit = {},
    val onSettings: () -> Unit = {},
)

/** The plan as it would be with [week] on it. */
internal fun PlanUiState.with(week: WeekFill): PlanUiState {
    val with = data.copy(cooks = data.cooks + week.cooks, meals = data.meals + week.meals)
    return copy(data = with, days = with.days(start, PlanMath.DAYS_IN_WEEK.toInt(), today))
}

/** "Fill my week" (PLAN-18): the week as suggested, which changes nothing until Use this plan. */
@Composable
internal fun FillContent(ui: FillUi?, state: PlanUiState, actions: FillActions) {
    val locale = LocalConfiguration.current.locales[0]
    val week = ui?.week
    val range = stringResource(R.string.plan_week_range, PlanDates.short(state.start, state.today, locale), PlanDates.short(state.end, state.today, locale))
    Column(Modifier.fillMaxWidth().fillMaxHeight(FILL_HEIGHT).navigationBarsPadding().padding(horizontal = 16.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SheetTitle(stringResource(R.string.plan_fill), range)
            when {
                ui == null || week == null && !ui.off -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                week == null -> FillOff(actions.onSettings)
                week.meals.isEmpty() && week.unfilled.isEmpty() -> Muted(stringResource(R.string.plan_fill_nothing))
                else -> {
                    Muted(stringResource(R.string.plan_fill_body))
                    PlanSwitch(stringResource(R.string.plan_fill_twice), stringResource(R.string.plan_fill_twice_body), ui.twice, actions.onTwice)
                    SuggestedWeek(week, state.with(week), actions.onAnother)
                }
            }
        }
        // Under the week, always in reach.
        if (week != null && week.meals.isNotEmpty()) {
            PlanButton(stringResource(R.string.plan_fill_use)) { actions.onUse(week) }
            TextButton(onClick = actions.onAgain, modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp)) { Text(stringResource(R.string.plan_fill_again)) }
        }
    }
}

/** Under the lowest budget Forkbook doesn't choose meals, and says so; planning by hand works as always. */
@Composable
private fun FillOff(onSettings: () -> Unit) {
    Warning(stringResource(R.string.plan_fill_off, amountText(NutrientKey.ENERGY_KCAL, BudgetFloor.MIN_BUDGET_FEMALE_KCAL)))
    TextButton(onClick = onSettings, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.settings_planning)) }
}

@Composable
private fun SuggestedWeek(week: WeekFill, state: PlanUiState, onAnother: (PlannedMeal) -> Unit) {
    val mealIds = week.meals.map { it.id }.toSet()
    val cookIds = week.cooks.map { it.id }.toSet()
    // A new recipe's other meals go with its first: one answer for all. Food cooked before answers for each meal.
    val firsts = week.meals.distinctBy { it.cook?.id }.map { it.id }.toSet()
    state.days.forEach { day ->
        val meals = day.meals.filter { it.id in mealIds }
        val batches = day.batches.filter { it.id in cookIds }
        if (meals.isEmpty() && batches.isEmpty()) return@forEach
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SuggestedDay(day, state)
            batches.forEach { cook -> BatchRow(cook, state, narrow = false, onClick = null) }
            meals.forEach { meal -> SuggestedMeal(meal, state, onAnother.takeIf { meal.cook?.id !in cookIds || meal.id in firsts }) }
        }
    }
    if (week.unfilled.isNotEmpty()) Warning(stringResource(R.string.plan_fill_unfilled, unfilledText(week.unfilled)))
    val unread = week.cooks.filter { it.recipeId in week.unread }.map { it.title }
    if (unread.isNotEmpty()) Warning(stringResource(R.string.plan_fill_unread, listText(unread)))
}

@Composable
private fun SuggestedDay(day: PlanDay, state: PlanUiState) {
    PartTitle(dayHeading(day.date, state.today))
    val protein = dayProteinText(day.total, state.budget.proteinG)
    dayEnergyText(day.total, state.budget.kcal)?.let { energy -> Muted(if (protein == null) energy else stringResource(R.string.plan_two, energy, protein)) }
    if (day.total.kcal != null && day.total.notCounted.isNotEmpty()) Muted(stringResource(R.string.plan_not_counted, mealsList(day.total.notCounted)))
}

@Composable
private fun SuggestedMeal(meal: PlannedMeal, state: PlanUiState, onAnother: ((PlannedMeal) -> Unit)?) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
        CoverImage(meal.cook?.recipe?.coverImagePath, Modifier.size(48.dp), corner = 10.dp, iconSize = 20.dp)
        Column(Modifier.weight(1f).padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(mealName(meal.meal)), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Text(meal.title, style = MaterialTheme.typography.titleSmall)
            mealNumbers(meal)?.let { Muted(it) }
            mealNote(meal, state)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        if (onAnother != null) {
            val label = stringResource(R.string.plan_fill_another, mealAndDay(meal.meal, meal.date, state.today))
            IconButton(onClick = { onAnother(meal) }) { Icon(painterResource(R.drawable.ic_swap), label) }
        }
    }
}

/** "Friday (dinner), Saturday (lunch and dinner)". */
@Composable
private fun unfilledText(meals: List<OpenMeal>): String {
    val locale = LocalConfiguration.current.locales[0]
    return meals.groupBy { it.date }.map { (date, open) ->
        stringResource(R.string.plan_fill_day, PlanDates.weekday(date, locale), mealsList(open.map { it.meal }).lowercase(locale))
    }.joinToString(", ")
}

private const val FILL_HEIGHT = 0.9f
