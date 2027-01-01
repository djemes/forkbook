package app.forkbook.ui.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.domain.plan.Leftover
import app.forkbook.core.domain.plan.Leftovers
import app.forkbook.core.domain.plan.MealPrep
import app.forkbook.core.model.CookState
import app.forkbook.core.model.MealKind
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.PlannedCook
import app.forkbook.core.model.PlannedMeal
import java.time.LocalDate

/** Another day or meal. Leftovers can't go before they're cooked, and what a later cook would leave behind is named. */
@Composable
internal fun MoveContent(meal: PlannedMeal, state: PlanUiState, onMove: (LocalDate, MealKind) -> Unit) {
    val cook = meal.cook
    val movesCook = cook != null && cook.state != CookState.COOKED && Leftovers.isFirst(meal, state.data.meals)
    val days = daysAhead(state.today).filter { cook == null || movesCook || it >= cook.date }
    var date by rememberSaveable(meal.id) { mutableStateOf(meal.date) }
    var to by rememberSaveable(meal.id) { mutableStateOf(meal.meal) }
    SheetColumn(stringResource(R.string.plan_move_title, meal.title)) {
        DayChips(days, listOf(date), state.today, onPick = { date = it })
        MealChips(to, onPick = { to = it })
        if (movesCook) TakenOff(Leftovers.before(date, cook, state.data.meals, meal.id).size)
        PlanButton(stringResource(R.string.plan_move_confirm), enabled = date >= state.today && (date != meal.date || to != meal.meal)) { onMove(date, to) }
    }
}

/** How many planned meals would come before their food is cooked, and so be taken off. */
@Composable
internal fun TakenOff(meals: Int) {
    if (meals == 0) return
    Text(pluralStringResource(R.plurals.plan_move_off, meals, meals), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
}

/** A meal and the days for what's left of a cook, one serving each. Starts on the next day with that meal still open. */
@Composable
internal fun PlaceContent(cook: PlannedCook, state: PlanUiState, onPlace: (List<LocalDate>, MealKind) -> Unit) {
    val days = daysAhead(maxOf(state.today, cook.date))
    var meal by rememberSaveable(cook.id) { mutableStateOf(MealKind.DINNER) }
    var picked by rememberSaveable(cook.id) { mutableStateOf<ArrayList<LocalDate>?>(null) }
    val chosen = picked ?: MealPrep.suggest(cook.date, days, 1) { state.isOpen(it, meal) }.ifEmpty { listOf(days.first { it > cook.date }) }
    // Under one whole serving, what there is goes to one day.
    val most = MealPrep.daysFor(state.left(cook)).coerceAtLeast(1)
    SheetColumn(stringResource(R.string.plan_place), stringResource(R.string.plan_two, cook.title, leftText(state.left(cook)))) {
        PartTitle(stringResource(R.string.plan_ahead_meal))
        MealChips(meal, onPick = { meal = it })
        EatingDays(days, chosen, most, cook.date, state.today) { picked = ArrayList(it) }
        PlanButton(stringResource(R.string.plan_add_confirm), enabled = chosen.isNotEmpty()) { onPlace(chosen, meal) }
    }
}

/** What to have for a meal: a recipe, something left over, or eating out. */
@Composable
internal fun AddMealContent(
    date: LocalDate,
    asked: MealKind?,
    state: PlanUiState,
    onRecipe: (MealKind) -> Unit,
    onLeftover: (PlannedCook, MealKind) -> Unit,
    onOut: (MealKind) -> Unit,
    onAhead: (MealKind) -> Unit = {},
) {
    var meal by rememberSaveable { mutableStateOf(asked ?: state.day(date)?.open?.firstOrNull() ?: MealKind.DINNER) }
    SheetColumn(stringResource(R.string.plan_add_title), dayHeading(date, state.today)) {
        MealChips(meal, onPick = { meal = it })
        roomText(state.room(date, meal))?.let { Muted(it) }
        SheetRow(R.drawable.ic_menu_book, stringResource(R.string.plan_choose_recipe)) { onRecipe(meal) }
        Leftovers.on(date, state.leftovers).forEach { left: Leftover ->
            SheetRow(R.drawable.ic_history, left.cook.title, stringResource(R.string.plan_two, leftoversFrom(left.cook), leftText(left.servings))) { onLeftover(left.cook, meal) }
        }
        SheetRow(R.drawable.ic_restaurant, stringResource(R.string.plan_out)) { onOut(meal) }
        SheetRow(R.drawable.ic_call_split, stringResource(R.string.plan_batch), stringResource(R.string.plan_batch_detail)) { onAhead(meal) }
    }
}

/** Eating out: a name, and a number only if the user has one. */
@Composable
internal fun OutDialog(old: PlannedMeal?, onDismiss: () -> Unit, onSave: (String, Double?) -> Unit) {
    val reader = amountReader(NutrientKey.ENERGY_KCAL)
    val name = stringResource(R.string.plan_out)
    var title by rememberSaveable { mutableStateOf(old?.title ?: name) }
    var kcal by rememberSaveable { mutableStateOf(reader.text(old?.typed?.kcal)) }
    val typed = reader.read(kcal, MEAL_KCAL)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.plan_out_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                AmountField(stringResource(R.string.plan_out_kcal), kcal, { kcal = it }, reader, MEAL_KCAL)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(title.trim().ifEmpty { name }, typed.base) }, enabled = typed.valid) { Text(stringResource(R.string.targets_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Two weeks from [from]: as far as the day chips go. */
internal fun daysAhead(from: LocalDate): List<LocalDate> = (0L until DAYS_OFFERED).map { from.plusDays(it) }

private const val DAYS_OFFERED = 14L
