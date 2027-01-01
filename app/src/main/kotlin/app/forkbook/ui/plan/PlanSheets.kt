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
import app.forkbook.core.domain.plan.ServingSteps
import app.forkbook.core.model.MealKind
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

@Composable
internal fun PlanButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 56.dp)) { Text(text) }
}

/** What one typed meal may come to, in kcal. */
internal val MEAL_KCAL = 1.0..5_000.0
