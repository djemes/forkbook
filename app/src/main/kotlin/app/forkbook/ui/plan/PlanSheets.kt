package app.forkbook.ui.plan

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.R
import app.forkbook.core.domain.plan.MealRoom
import app.forkbook.core.domain.plan.PlanFit
import app.forkbook.core.domain.plan.ServingSteps
import app.forkbook.core.model.MealKind
import app.forkbook.core.model.MealStorage
import app.forkbook.core.model.PlannedCook
import app.forkbook.core.model.PlannedMeal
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

    /** The recipe picker; [ahead] chooses what to cook ahead, for [CookAheadContent] to spread, and [swap] is a planned meal to replace. */
    data class Pick(val date: LocalDate, val meal: MealKind, val ahead: Boolean = false, val swap: String? = null) : PlanSheet

    data class Swap(val id: String) : PlanSheet

    /** "Fill my week", for the week on screen. */
    data object Fill : PlanSheet {
        private fun readResolve(): Any = Fill
    }

    /** Cooking a recipe on [date] for other days. */
    data class Ahead(val date: LocalDate, val meal: MealKind, val recipeId: String, val title: String, val servings: Double) : PlanSheet

    data class MoveCook(val id: String) : PlanSheet

    /** Eating out on a day, or the planned one being changed. */
    data class Out(val date: LocalDate, val meal: MealKind, val id: String? = null) : PlanSheet
}

@Composable
internal fun PlanSheets(sheet: PlanSheet?, state: PlanUiState, viewModel: PlanViewModel, suggest: SuggestViewModel, nav: PlanNav, onSheet: (PlanSheet?) -> Unit) {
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
                PlaceContent(cook, state) { days, meal ->
                    close()
                    viewModel.addLeftovers(cook, days, meal)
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
                onAhead = { onSheet(PlanSheet.Pick(sheet.date, it, ahead = true)) },
            )
        }
        is PlanSheet.Pick -> PickSheet(sheet, state, viewModel, suggest, onSheet)
        is PlanSheet.Swap -> OrGone(state.meal(sheet.id), close) { meal -> SwapSheet(meal, state, suggest, onSheet) }
        is PlanSheet.Fill -> FillSheet(state, suggest, nav, close)
        is PlanSheet.Ahead -> PlanSheetFrame(close) {
            CookAheadContent(sheet, state) { servings, days, meal ->
                close()
                viewModel.cookAhead(sheet, servings, days, meal)
            }
        }
        is PlanSheet.MoveCook -> OrGone(state.cook(sheet.id), close) { cook ->
            PlanSheetFrame(close) {
                MoveCookContent(cook, state) { date ->
                    close()
                    viewModel.moveCook(cook, date)
                }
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

@Composable
private fun PickSheet(sheet: PlanSheet.Pick, state: PlanUiState, viewModel: PlanViewModel, suggest: SuggestViewModel, onSheet: (PlanSheet?) -> Unit) {
    val recipes by viewModel.recipes.collectAsStateWithLifecycle()
    val text by viewModel.searchText.collectAsStateWithLifecycle()
    // The search starts empty each time the picker opens.
    LaunchedEffect(Unit) { viewModel.setSearch("") }
    // What's cooked ahead is eaten on other days, so one day's room says nothing about it.
    val room = if (sheet.ahead) MealRoom(null, null) else state.room(sheet.date, sheet.meal, without = sheet.swap)
    val against = state.checks.filterValues { it.isOut }.keys
    PlanSheetFrame({
        suggest.closeSwap()
        onSheet(null)
    }) {
        RecipePickerContent(
            subtitle = if (sheet.ahead) aheadOn(sheet.date, state.today) else mealAndDay(sheet.meal, sheet.date, state.today),
            room = room,
            choices = recipes?.let { PlanFit.choices(it, room, last = against) },
            searching = text.isNotBlank(),
            onSearch = viewModel::setSearch,
            checks = state.checks,
            onPick = {
                if (sheet.ahead) {
                    onSheet(PlanSheet.Ahead(sheet.date, sheet.meal, it.id, it.title, it.openingServings))
                } else {
                    onSheet(null)
                    val old = sheet.swap?.let(state::meal)
                    if (old == null) viewModel.addRecipe(it, sheet.date, sheet.meal) else suggest.swap(old, it)
                }
            },
        )
    }
}

@Composable
private fun SwapSheet(meal: PlannedMeal, state: PlanUiState, suggest: SuggestViewModel, onSheet: (PlanSheet?) -> Unit) {
    val ui by suggest.swap.collectAsStateWithLifecycle()
    LaunchedEffect(meal.id) { suggest.openSwap(meal) }
    PlanSheetFrame({
        suggest.closeSwap()
        onSheet(null)
    }) {
        SwapContent(
            meal,
            ui?.takeIf { it.mealId == meal.id } ?: SwapUi(meal.id),
            state,
            SwapActions(
                onReason = { suggest.setReason(meal, it) },
                onDisliked = { suggest.setDisliked(meal, it) },
                onPick = {
                    onSheet(null)
                    suggest.swap(meal, it.recipe, it.servings)
                },
                onAll = { onSheet(PlanSheet.Pick(meal.date, meal.meal, swap = meal.id)) },
            ),
        )
    }
}

@Composable
private fun FillSheet(state: PlanUiState, suggest: SuggestViewModel, nav: PlanNav, close: () -> Unit) {
    val ui by suggest.fill.collectAsStateWithLifecycle()
    val leave = {
        suggest.closeFill()
        close()
    }
    LaunchedEffect(state.start) { suggest.openFill(state.start) }
    PlanSheetFrame(leave) {
        FillContent(
            ui,
            state,
            FillActions(
                onTwice = { suggest.setTwice(state.start, it) },
                onAnother = { suggest.another(state.start, it) },
                onAgain = { suggest.suggestAgain(state.start) },
                onUse = {
                    leave()
                    suggest.use(it)
                },
                onSettings = {
                    leave()
                    nav.settings()
                },
            ),
        )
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
    /** The fridge or the freezer, for a leftover. */
    val onStorage: (MealStorage) -> Unit = {},
    /** How much of a cook made ahead is made. */
    val onCookServings: (Double) -> Unit = {},
    val onStartCooking: () -> Unit = {},
    val onOpenRecipe: () -> Unit = {},
    val onCooked: () -> Unit = {},
    val onMove: () -> Unit = {},
    val onPlace: () -> Unit = {},
    /** Another recipe for this meal. */
    val onSwap: () -> Unit = {},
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
        onStorage = { viewModel.setStorage(meal, it) },
        onMove = { onSheet(PlanSheet.Move(meal.id)) },
        onSwap = { onSheet(PlanSheet.Swap(meal.id)) },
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
    onCookServings = { viewModel.setCooked(cook, it) },
    onMove = { onSheet(PlanSheet.MoveCook(cook.id)) },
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

@Composable
private fun aheadOn(date: LocalDate, today: LocalDate): String = stringResource(R.string.plan_two, stringResource(R.string.plan_batch), dayHeading(date, today))

@Composable
internal fun PlanButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 56.dp)) { Text(text) }
}

/** What one typed meal may come to, in kcal. */
internal val MEAL_KCAL = 1.0..5_000.0
