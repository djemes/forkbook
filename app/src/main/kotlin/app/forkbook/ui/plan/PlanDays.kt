package app.forkbook.ui.plan

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.domain.plan.PlanDay
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.PlanEntryState
import app.forkbook.core.model.PlannedCook
import app.forkbook.ui.common.SwipeToDelete
import app.forkbook.ui.nutrition.amountText
import java.time.LocalDate

// The days of the plan's week (PLAN-3): each a section in Forkcast's look, its total in words and as a thin bar.

@Composable
internal fun DaySection(day: PlanDay, state: PlanUiState, actions: PlanPageActions, modifier: Modifier = Modifier, narrow: Boolean = false) {
    val ahead = day.date >= state.today
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(20.dp))
            .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
    ) {
        DayHeading(day, state, actions.takeIf { ahead }, narrow)
        if (ahead && state.prepOpen(day)) PrepRow { actions.onPrep(day.date) }
        day.batches.forEach { cook -> key(cook.id) { BatchRow(cook, state, narrow) { actions.onCook(cook) } } }
        day.meals.forEach { meal ->
            // A fixed meal swiped off stays as "not on this day": the state in the key gives it a new row to swipe.
            key(meal.id, meal.state) {
                val removable = ahead && meal.state == PlanEntryState.PLANNED
                SwipeToDelete(stringResource(R.string.plan_remove), enabled = removable, onDelete = { actions.onRemove(meal) }) {
                    MealRow(meal, state, narrow, onRemove = { actions.onRemove(meal) }.takeIf { removable }) { actions.onMeal(meal) }
                }
            }
        }
        if (ahead) day.open.forEach { kind -> key(kind) { OpenMealRow(kind, state, day) { actions.onAdd(day.date, kind) } } }
        if (!ahead && day.meals.isEmpty() && day.batches.isEmpty()) Muted(stringResource(R.string.plan_nothing), Modifier.padding(8.dp))
    }
}

@Composable
private fun DayHeading(day: PlanDay, state: PlanUiState, actions: PlanPageActions?, narrow: Boolean) {
    val budget = state.budget
    val kcal = day.total.kcal
    val limit = budget.kcal
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth().padding(start = 8.dp)) {
        Column(Modifier.weight(1f).padding(top = 8.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            DayName(day.date, state.today, narrow)
            dayEnergyText(day.total, limit)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface) }
            if (kcal != null && limit != null) {
                BudgetBar(kcal, limit)
                if (kcal > limit) Text(overText(kcal, limit), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            }
            dayProteinText(day.total, budget.proteinG)?.let { Muted(it) }
            // A total that leaves meals out says so, or it reads as the whole day (PLAN-5).
            if (kcal != null && day.total.notCounted.isNotEmpty()) {
                Text(
                    stringResource(R.string.plan_not_counted, mealsList(day.total.notCounted)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (actions != null) {
            val label = stringResource(R.string.plan_add_to, dayHeading(day.date, state.today))
            IconButton(onClick = { actions.onAdd(day.date, null) }) { Icon(painterResource(R.drawable.ic_add), label) }
        }
    }
}

/** The short weekday in a narrow column, where "Segunda-feira" would break inside the word. It's read out in full. */
@Composable
private fun DayName(date: LocalDate, today: LocalDate, narrow: Boolean) {
    val name = dayHeading(date, today)
    val short = narrow && date != today
    Text(
        if (short) PlanDates.headingShort(date, LocalConfiguration.current.locales[0]) else name,
        style = if (narrow) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.semantics {
            heading()
            if (short) contentDescription = name
        },
    )
}

@Composable
private fun overText(kcal: Double, budget: Double): String = stringResource(R.string.plan_over, amountText(NutrientKey.ENERGY_KCAL, kcal - budget))

/** What's cooked and not planned yet (PLAN-4). A tap opens the cook, where it can be planned for a day. */
@Composable
internal fun LeftoverStrip(state: PlanUiState, onCook: (PlannedCook) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PartTitle(stringResource(R.string.plan_leftovers))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            state.leftovers.forEach { left ->
                AssistChip(onClick = { onCook(left.cook) }, label = { Text(stringResource(R.string.plan_two, left.cook.title, servingsText(left.servings))) })
            }
        }
    }
}

@Composable
internal fun FoldRow(text: String, shown: Boolean, onToggle: () -> Unit) {
    val said = stringResource(if (shown) R.string.shopping_section_shown else R.string.shopping_section_folded)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onToggle)
            .semantics { heading(); stateDescription = said }
            .padding(horizontal = 8.dp),
    ) {
        Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
        Icon(painterResource(if (shown) R.drawable.ic_expand_less else R.drawable.ic_expand_more), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    }
}
