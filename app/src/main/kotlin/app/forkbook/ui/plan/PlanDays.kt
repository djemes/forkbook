package app.forkbook.ui.plan

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.domain.plan.Leftovers
import app.forkbook.core.domain.plan.PlanDay
import app.forkbook.core.model.CookState
import app.forkbook.core.model.MealKind
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.PlanEntryKind
import app.forkbook.core.model.PlanEntryState
import app.forkbook.core.model.PlannedCook
import app.forkbook.core.model.PlannedMeal
import app.forkbook.ui.common.SwipeToDelete
import app.forkbook.ui.nutrition.amountText
import app.forkbook.ui.recipe.CoverImage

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
            Text(
                dayHeading(day.date, state.today),
                style = if (narrow) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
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

@Composable
private fun overText(kcal: Double, budget: Double): String = stringResource(R.string.plan_over, amountText(NutrientKey.ENERGY_KCAL, kcal - budget))

@Composable
private fun MealRow(meal: PlannedMeal, state: PlanUiState, narrow: Boolean, onRemove: (() -> Unit)?, onClick: () -> Unit) {
    val skipped = meal.state == PlanEntryState.SKIPPED
    val remove = stringResource(R.string.plan_remove)
    PlanRow(
        picture = {
            when (meal.kind) {
                PlanEntryKind.COOK -> Cover(meal.cook)
                PlanEntryKind.FIXED, PlanEntryKind.OUT -> RowIcon(R.drawable.ic_restaurant)
            }
        },
        narrow = narrow,
        modifier = Modifier.semantics {
            if (onRemove != null) customActions = listOf(CustomAccessibilityAction(remove) { onRemove(); true })
        },
        onClick = onClick,
    ) {
        Text(stringResource(mealName(meal.meal)), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(
            meal.title,
            style = MaterialTheme.typography.titleSmall.copy(textDecoration = if (skipped) TextDecoration.LineThrough else null),
            color = if (skipped) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        if (!skipped) mealNumbers(meal)?.let { Muted(it) }
        mealNote(meal, state)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** "1½ servings · 980 kcal · 57 g protein": the servings only when they aren't one. */
@Composable
internal fun mealNumbers(meal: PlannedMeal): String? {
    val numbers = numbersText(meal.numbers)
    val servings = servingsText(meal.servings).takeIf { meal.kind == PlanEntryKind.COOK && meal.servings != 1.0 } ?: return numbers
    return numbers?.let { stringResource(R.string.plan_two, servings, it) } ?: servings
}

/** What the row says about its food: skipped, cooked, how much is made, or whose leftovers these are. */
@Composable
private fun mealNote(meal: PlannedMeal, state: PlanUiState): String? {
    if (meal.state == PlanEntryState.SKIPPED) return stringResource(if (meal.kind == PlanEntryKind.FIXED) R.string.plan_not_today else R.string.plan_skipped)
    val cook = meal.cook ?: return null
    return when {
        !Leftovers.isFirst(meal, state.data.meals) -> leftoversFrom(cook)
        cook.state == CookState.COOKED -> stringResource(R.string.plan_cooked)
        cook.servings > meal.servings -> stringResource(R.string.plan_makes, servingsText(cook.servings))
        else -> null
    }
}

@Composable
internal fun leftoversFrom(cook: PlannedCook): String =
    stringResource(R.string.plan_leftovers_from, PlanDates.heading(cook.date, LocalConfiguration.current.locales[0]))

/** A cook with no meal on its own day: made ahead for others. */
@Composable
private fun BatchRow(cook: PlannedCook, state: PlanUiState, narrow: Boolean, onClick: () -> Unit) {
    PlanRow(
        picture = { Cover(cook) },
        narrow = narrow,
        onClick = onClick,
    ) {
        Text(stringResource(R.string.plan_batch), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(cook.title, style = MaterialTheme.typography.titleSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
        Muted(
            when (cook.state) {
                CookState.COOKED -> stringResource(R.string.plan_cooked)
                CookState.SKIPPED -> stringResource(R.string.plan_skipped)
                CookState.PLANNED -> stringResource(R.string.plan_makes, servingsText(cook.servings))
            },
        )
        val left = state.left(cook)
        if (cook.state != CookState.SKIPPED && left >= Leftovers.SMALLEST) {
            Text(leftText(left), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A meal to plan: "Choose dinner", and the room it has. */
@Composable
private fun OpenMealRow(kind: MealKind, state: PlanUiState, day: PlanDay, onClick: () -> Unit) {
    PlanRow(picture = null, onClick = onClick) {
        Text(stringResource(mealName(kind)), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(stringResource(R.string.plan_choose), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        roomText(state.room(day.date, kind))?.let { Muted(it) }
    }
}

@Composable
private fun PlanRow(
    picture: (@Composable () -> Unit)?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** One of seven columns: no room for a picture. */
    narrow: Boolean = false,
    content: @Composable () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(role = Role.Button, onClick = onClick)
            .then(modifier)
            .padding(8.dp),
    ) {
        if (!narrow) picture?.invoke()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) { content() }
    }
}

@Composable
private fun Cover(cook: PlannedCook?) = CoverImage(cook?.recipe?.coverImagePath, Modifier.size(48.dp), corner = 10.dp, iconSize = 20.dp)

@Composable
private fun RowIcon(@DrawableRes icon: Int) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) { Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp)) }
}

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
