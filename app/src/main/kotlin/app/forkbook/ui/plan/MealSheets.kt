package app.forkbook.ui.plan

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.forkbook.R
import app.forkbook.core.domain.plan.Leftovers
import app.forkbook.core.domain.plan.MealPrep
import app.forkbook.core.domain.plan.ServingSteps
import app.forkbook.core.model.CookState
import app.forkbook.core.model.PlanEntryKind
import app.forkbook.core.model.PlanEntryState
import app.forkbook.core.model.PlannedCook
import app.forkbook.core.model.PlannedMeal
import app.forkbook.ui.format.Formats
import java.time.LocalDate

/** One planned meal: how much of it is the user's, and what can be done with it. Changes of servings are saved as they're made. */
@Composable
internal fun MealContent(meal: PlannedMeal, state: PlanUiState, actions: MealSheetActions) {
    val cook = meal.cook
    val planned = meal.state == PlanEntryState.PLANNED
    val first = Leftovers.isFirst(meal, state.data.meals)
    // The sheet's own copy, so quick taps don't wait for the database.
    var steps by remember(meal.id) { mutableStateOf(stepsOf(meal, state, first)) }
    var removing by rememberSaveable(meal.id) { mutableStateOf(false) }
    val rest = if (cook != null && first) state.data.meals.filter { it.cook?.id == cook.id && it.id != meal.id } else emptyList()
    SheetColumn(meal.title, mealAndDay(meal.meal, meal.date, state.today)) {
        if (planned) mealNumbers(meal)?.let { Muted(it) }
        CheckWarning(state.checks[cook?.recipeId])
        if (cook != null) {
            val change = { to: ServingSteps ->
                steps = to
                actions.onServings(to)
            }
            if (planned) Servings(steps, change)
            val left = if (planned) steps.left else state.left(cook)
            if (!first) {
                Muted(leftoversFrom(cook))
                if (planned) StorageChoice(meal, actions.onStorage)
            }
            if (left >= Leftovers.SMALLEST) Muted(leftText(left))
            if (first) PutAway(MealPrep.stored(cook, state.data.meals))
            CookRows(cook, state, left, meal.date, actions)
        }
        if (cook != null && meal.date >= state.today) SheetRow(R.drawable.ic_swap, stringResource(R.string.plan_swap), onClick = actions.onSwap)
        if (meal.kind == PlanEntryKind.OUT) SheetRow(R.drawable.ic_edit, stringResource(R.string.plan_edit), onClick = actions.onEditOut)
        if (meal.kind == PlanEntryKind.FIXED) {
            SheetRow(R.drawable.ic_edit, stringResource(R.string.plan_fixed_edit), onClick = actions.onSettings)
        } else {
            SheetRow(R.drawable.ic_today, stringResource(R.string.plan_move), onClick = actions.onMove)
        }
        SkipRow(meal, actions.onSkip)
        if (meal.kind != PlanEntryKind.FIXED) {
            SheetRow(R.drawable.ic_delete, stringResource(R.string.plan_remove), error = true) { if (rest.isEmpty()) actions.onRemove(false) else removing = true }
        }
    }
    if (removing) RemoveDialog(meal.title, rest.size, onDismiss = { removing = false }, onRemove = actions.onRemove)
}

@Composable
private fun SkipRow(meal: PlannedMeal, onSkip: (Boolean) -> Unit) {
    val planned = meal.state == PlanEntryState.PLANNED
    val fixed = meal.kind == PlanEntryKind.FIXED
    val text = when {
        planned -> if (fixed) R.string.plan_not_today else R.string.plan_skip
        else -> R.string.plan_unskip
    }
    SheetRow(if (planned) R.drawable.ic_remove_circle else R.drawable.ic_check_circle, stringResource(text)) { onSkip(planned) }
}

private fun stepsOf(meal: PlannedMeal, state: PlanUiState, first: Boolean): ServingSteps {
    val cook = meal.cook ?: return ServingSteps(1.0, 1.0)
    val others = state.data.meals.filter { it.cook?.id == cook.id && it.id != meal.id && it.state == PlanEntryState.PLANNED }.sumOf { it.servings }
    return ServingSteps(cook.servings, meal.servings, others + cook.goneServings, canCookMore = first && cook.state != CookState.COOKED)
}

@Composable
private fun Servings(steps: ServingSteps, onChange: (ServingSteps) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    Stepper(
        stringResource(R.string.plan_mine),
        Formats.number(steps.mine, locale),
        steps.canMineLess,
        steps.canMineMore,
        onLess = { onChange(steps.mineLess()) },
        onMore = { onChange(steps.mineMore()) },
    )
    if (!steps.canCookMore) return
    Stepper(
        stringResource(R.string.plan_to_cook),
        Formats.number(steps.cooked, locale),
        steps.canCookedLess,
        steps.canCookedMore,
        onLess = { onChange(steps.cookedLess()) },
        onMore = { onChange(steps.cookedMore()) },
    )
}

/** What can be done with the food itself, the same for a meal and for a batch. */
@Composable
private fun CookRows(cook: PlannedCook, state: PlanUiState, left: Double, date: LocalDate, actions: MealSheetActions) {
    val open = cook.recipe != null
    val toCook = cook.state != CookState.COOKED
    if (open && toCook && date >= cook.date) SheetRow(R.drawable.ic_play_arrow, stringResource(R.string.cooking_start), onClick = actions.onStartCooking)
    if (open) SheetRow(R.drawable.ic_menu_book, stringResource(R.string.plan_open_recipe), onClick = actions.onOpenRecipe)
    if (open && toCook && cook.date <= state.today) SheetRow(R.drawable.ic_check, stringResource(R.string.plan_mark_cooked), onClick = actions.onCooked)
    if (left >= Leftovers.SMALLEST && cook.state != CookState.SKIPPED) {
        SheetRow(R.drawable.ic_add, stringResource(R.string.plan_place), onClick = actions.onPlace)
        if (!toCook) SheetRow(R.drawable.ic_remove_circle, stringResource(R.string.plan_gone), stringResource(R.string.plan_gone_detail), onClick = actions.onGone)
    }
}

/** A cook with no meal on its day, or one whose leftovers were tapped. */
@Composable
internal fun CookContent(cook: PlannedCook, state: PlanUiState, actions: MealSheetActions) {
    val left = state.left(cook)
    val meals = state.data.meals.count { it.cook?.id == cook.id }
    var removing by rememberSaveable(cook.id) { mutableStateOf(false) }
    SheetColumn(cook.title, dayHeading(cook.date, state.today)) {
        if (cook.state == CookState.PLANNED) CookServings(cook, left, actions.onCookServings) else Muted(stringResource(R.string.plan_makes, servingsText(cook.servings)))
        if (left >= Leftovers.SMALLEST) Muted(leftText(left))
        PutAway(MealPrep.stored(cook, state.data.meals))
        CookRows(cook, state, left, cook.date, actions)
        // With a meal on its own day, moving that meal moves it.
        if (cook.state == CookState.PLANNED && state.data.meals.none { it.cook?.id == cook.id && it.date == cook.date }) {
            SheetRow(R.drawable.ic_today, stringResource(R.string.plan_move), onClick = actions.onMove)
        }
        SheetRow(R.drawable.ic_delete, stringResource(R.string.plan_remove), error = true) { if (meals == 0) actions.onRemove(true) else removing = true }
    }
    if (removing) {
        AlertDialog(
            onDismissRequest = { removing = false },
            title = { Text(stringResource(R.string.plan_remove_title, cook.title)) },
            text = { Text(pluralStringResource(R.plurals.plan_remove_cook_body, meals, meals)) },
            confirmButton = { TextButton(onClick = { actions.onRemove(true) }) { Text(stringResource(R.string.plan_remove)) } },
            dismissButton = { TextButton(onClick = { removing = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** How much to make, never under what's planned for a day. */
@Composable
private fun CookServings(cook: PlannedCook, left: Double, onServings: (Double) -> Unit) {
    // The sheet's own copy, so quick taps don't wait for the database.
    var steps by remember(cook.id) { mutableStateOf(ServingSteps(cook.servings, 0.0, cook.servings - left)) }
    val change = { to: ServingSteps ->
        steps = to
        onServings(to.cooked)
    }
    Stepper(
        stringResource(R.string.plan_to_cook),
        Formats.number(steps.cooked, LocalConfiguration.current.locales[0]),
        steps.canCookedLess,
        steps.canCookedMore,
        onLess = { change(steps.cookedLess()) },
        onMore = { change(steps.cookedMore()) },
    )
}

/** Removing the meal a cook was planned with, when other days eat its leftovers. */
@Composable
private fun RemoveDialog(title: String, rest: Int, onDismiss: () -> Unit, onRemove: (Boolean) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.plan_remove_title, title)) },
        text = { Text(pluralStringResource(R.plurals.plan_remove_body, rest, rest)) },
        confirmButton = {
            // Two answers and a way out don't fit side by side at a large font: they stack.
            Column {
                TextButton(onClick = { onRemove(false) }) { Text(stringResource(R.string.plan_remove_one)) }
                TextButton(onClick = { onRemove(true) }) { Text(stringResource(R.string.plan_remove_all)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}
