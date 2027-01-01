package app.forkbook.ui.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.R
import app.forkbook.core.domain.plan.Leftover
import app.forkbook.core.domain.plan.Leftovers
import app.forkbook.core.domain.plan.ServingSteps
import app.forkbook.core.model.CookState
import app.forkbook.core.model.MealKind
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.PlanEntryKind
import app.forkbook.core.model.PlanEntryState
import app.forkbook.core.model.PlannedCook
import app.forkbook.core.model.PlannedMeal
import app.forkbook.ui.format.Formats
import java.io.Serializable
import java.time.LocalDate

/** Which of the plan's sheets is open; kept through rotation and process death. */
internal sealed interface PlanSheet : Serializable {
    data class Meal(val id: String) : PlanSheet

    data class Move(val id: String) : PlanSheet

    data class Cook(val id: String) : PlanSheet

    /** A day for a cook's leftovers. */
    data class Place(val cookId: String) : PlanSheet

    data class Add(val date: LocalDate, val meal: MealKind?) : PlanSheet

    data class Pick(val date: LocalDate, val meal: MealKind) : PlanSheet

    /** Eating out on a day, or the planned one being changed. */
    data class Out(val date: LocalDate, val meal: MealKind, val id: String? = null) : PlanSheet
}

@Composable
internal fun PlanSheets(sheet: PlanSheet?, state: PlanUiState, viewModel: PlanViewModel, nav: PlanNav, onSheet: (PlanSheet?) -> Unit) {
    val close = { onSheet(null) }
    val shop by viewModel.shopChoices.collectAsStateWithLifecycle()
    shop?.let { choices -> PlanSheetFrame(viewModel::closeShopping) { ShopWeekContent(choices, state.today) { viewModel.addToShopping(it) } } }
    when (sheet) {
        is PlanSheet.Meal -> OrGone(state.meal(sheet.id), close) { meal -> PlanSheetFrame(close) { MealContent(meal, state, mealActions(meal, viewModel, nav, onSheet)) } }
        is PlanSheet.Move -> OrGone(state.meal(sheet.id), close) { meal ->
            PlanSheetFrame(close) {
                MoveContent(meal, state) { date, to ->
                    close()
                    viewModel.move(meal, date, to)
                }
            }
        }
        is PlanSheet.Cook -> OrGone(state.cook(sheet.id), close) { cook -> PlanSheetFrame(close) { CookContent(cook, state, mealActions(cook, viewModel, nav, onSheet)) } }
        is PlanSheet.Place -> OrGone(state.cook(sheet.cookId), close) { cook ->
            PlanSheetFrame(close) {
                PlaceContent(cook, state) { date, meal ->
                    close()
                    viewModel.addLeftover(cook, date, meal)
                }
            }
        }
        is PlanSheet.Add -> PlanSheetFrame(close) {
            AddMealContent(
                sheet.date,
                sheet.meal,
                state,
                onRecipe = { onSheet(PlanSheet.Pick(sheet.date, it)) },
                onLeftover = { cook, meal ->
                    close()
                    viewModel.addLeftover(cook, sheet.date, meal)
                },
                onOut = { onSheet(PlanSheet.Out(sheet.date, it)) },
            )
        }
        is PlanSheet.Pick -> {
            val recipes by viewModel.recipes.collectAsStateWithLifecycle()
            val text by viewModel.searchText.collectAsStateWithLifecycle()
            // The search starts empty each time the picker opens.
            LaunchedEffect(Unit) { viewModel.setSearch("") }
            PlanSheetFrame(close) {
                RecipePickerContent(
                    subtitle = mealAndDay(sheet.meal, sheet.date, state.today),
                    room = state.room(sheet.date, sheet.meal),
                    choices = recipes?.let { viewModel.choices(it, sheet.date, sheet.meal) },
                    searching = text.isNotBlank(),
                    onSearch = viewModel::setSearch,
                    onPick = {
                        close()
                        viewModel.addRecipe(it, sheet.date, sheet.meal)
                    },
                )
            }
        }
        is PlanSheet.Out -> {
            val old = sheet.id?.let { state.meal(it) }
            OutDialog(old, onDismiss = close) { title, kcal ->
                close()
                if (old == null) viewModel.addOut(sheet.date, sheet.meal, title, kcal) else viewModel.changeOut(old.id, title, kcal)
            }
        }
        null -> Unit
    }
}

/** A sheet about something that's gone, as after an Undo, closes. */
@Composable
private fun <T : Any> OrGone(thing: T?, onGone: () -> Unit, content: @Composable (T) -> Unit) {
    if (thing == null) LaunchedEffect(Unit) { onGone() } else content(thing)
}

/** What a meal's or a cook's sheet can do. */
internal data class MealSheetActions(
    val onServings: (ServingSteps) -> Unit = {},
    val onStartCooking: () -> Unit = {},
    val onOpenRecipe: () -> Unit = {},
    val onCooked: () -> Unit = {},
    val onMove: () -> Unit = {},
    val onPlace: () -> Unit = {},
    val onSkip: (Boolean) -> Unit = {},
    val onGone: () -> Unit = {},
    val onEditOut: () -> Unit = {},
    val onSettings: () -> Unit = {},
    /** True takes every meal from the same cook off too. */
    val onRemove: (Boolean) -> Unit = {},
)

private fun mealActions(meal: PlannedMeal, viewModel: PlanViewModel, nav: PlanNav, onSheet: (PlanSheet?) -> Unit): MealSheetActions {
    val shared = meal.cook?.let { mealActions(it, viewModel, nav, onSheet) } ?: MealSheetActions()
    return shared.copy(
        onServings = { viewModel.setServings(meal.id, it.cooked, it.mine) },
        onMove = { onSheet(PlanSheet.Move(meal.id)) },
        onSkip = {
            onSheet(null)
            viewModel.setSkipped(meal, it)
        },
        onEditOut = { onSheet(PlanSheet.Out(meal.date, meal.meal, meal.id)) },
        onSettings = {
            onSheet(null)
            nav.settings()
        },
        onRemove = {
            onSheet(null)
            viewModel.remove(meal, it)
        },
    )
}

private fun mealActions(cook: PlannedCook, viewModel: PlanViewModel, nav: PlanNav, onSheet: (PlanSheet?) -> Unit) = MealSheetActions(
    onStartCooking = {
        onSheet(null)
        cook.recipeId?.let { nav.startCooking(it, cook.servings) }
    },
    onOpenRecipe = {
        onSheet(null)
        cook.recipeId?.let(nav.openRecipe)
    },
    onCooked = {
        onSheet(null)
        viewModel.markCooked(cook)
    },
    onPlace = { onSheet(PlanSheet.Place(cook.id)) },
    onGone = {
        onSheet(null)
        viewModel.markGone(cook)
    },
    onRemove = {
        onSheet(null)
        viewModel.removeCook(cook)
    },
)

@Composable
internal fun mealAndDay(meal: MealKind, date: LocalDate, today: LocalDate): String = stringResource(R.string.plan_two, stringResource(mealName(meal)), dayHeading(date, today))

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
        if (cook != null) {
            val change = { to: ServingSteps ->
                steps = to
                actions.onServings(to)
            }
            if (planned) Servings(steps, change)
            val left = if (planned) steps.left else state.left(cook)
            if (!first) Muted(leftoversFrom(cook))
            if (left >= Leftovers.SMALLEST) Muted(leftText(left))
            CookRows(cook, state, left, meal.date, actions)
        }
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
        Muted(stringResource(R.string.plan_makes, servingsText(cook.servings)))
        if (left >= Leftovers.SMALLEST) Muted(leftText(left))
        CookRows(cook, state, left, cook.date, actions)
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

/** Another day or meal. Leftovers can't go before they're cooked, and what a later cook would leave behind is named. */
@Composable
internal fun MoveContent(meal: PlannedMeal, state: PlanUiState, onMove: (LocalDate, MealKind) -> Unit) {
    val cook = meal.cook
    val movesCook = cook != null && cook.state != CookState.COOKED && Leftovers.isFirst(meal, state.data.meals)
    val days = daysAhead(state.today).filter { cook == null || movesCook || it >= cook.date }
    var date by rememberSaveable(meal.id) { mutableStateOf(meal.date) }
    var to by rememberSaveable(meal.id) { mutableStateOf(meal.meal) }
    SheetColumn(stringResource(R.string.plan_move_title, meal.title)) {
        DayChips(days, date, state.today, onPick = { date = it })
        MealChips(to, onPick = { to = it })
        val off = if (movesCook) Leftovers.before(date, cook, state.data.meals, meal.id) else emptyList()
        if (off.isNotEmpty()) {
            Text(pluralStringResource(R.plurals.plan_move_off, off.size, off.size), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        }
        PlanButton(stringResource(R.string.plan_move_confirm), enabled = date >= state.today && (date != meal.date || to != meal.meal)) { onMove(date, to) }
    }
}

/** A day and a meal for what's left of a cook. */
@Composable
internal fun PlaceContent(cook: PlannedCook, state: PlanUiState, onPlace: (LocalDate, MealKind) -> Unit) {
    val days = daysAhead(maxOf(state.today, cook.date))
    var date by rememberSaveable(cook.id) { mutableStateOf(days.first().let { if (it == cook.date) it.plusDays(1) else it }) }
    var meal by rememberSaveable(cook.id) { mutableStateOf(MealKind.DINNER) }
    SheetColumn(stringResource(R.string.plan_place), stringResource(R.string.plan_two, cook.title, leftText(state.left(cook)))) {
        DayChips(days, date, state.today, onPick = { date = it })
        MealChips(meal, onPick = { meal = it })
        PlanButton(stringResource(R.string.plan_add_confirm)) { onPlace(date, meal) }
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

@Composable
internal fun PlanButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 56.dp)) { Text(text) }
}

/** Two weeks from [from]: as far as the day chips go. */
internal fun daysAhead(from: LocalDate): List<LocalDate> = (0L until DAYS_OFFERED).map { from.plusDays(it) }

/** What one typed meal may come to, in kcal. */
internal val MEAL_KCAL = 1.0..5_000.0
private const val DAYS_OFFERED = 14L
