package app.forkbook.ui.plan

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.forkbook.R
import app.forkbook.core.data.Clock
import app.forkbook.core.data.plan.PlanRepository
import app.forkbook.core.data.plan.PlanUndo
import app.forkbook.core.data.today
import app.forkbook.core.domain.plan.PlanDay
import app.forkbook.core.model.MealKind
import app.forkbook.core.model.PlanEntryState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

/** What was planned from a recipe's page, for its snackbar. */
class AddedToPlan internal constructor(val date: LocalDate, val meal: MealKind, val undo: PlanUndo)

/** ⋮ › Add to plan on a recipe's page (PLAN-4). */
@HiltViewModel
class AddToPlanViewModel @Inject constructor(private val plan: PlanRepository, private val clock: Clock) : ViewModel() {
    private val offered = MutableStateFlow<List<PlanDay>>(emptyList())

    /** The next two weeks as they're planned, while the sheet is open. */
    val days: StateFlow<List<PlanDay>> = offered.asStateFlow()

    private val events = Channel<AddedToPlan>(Channel.BUFFERED)
    val event: Flow<AddedToPlan> = events.receiveAsFlow()

    fun open() = viewModelScope.launch {
        val today = clock.today()
        offered.value = plan.read(today).days(today, daysAhead(today).size, today)
    }

    fun close() {
        offered.value = emptyList()
    }

    /** [servings] are what the page shows: that's what is cooked, and one of them is the user's. */
    fun add(recipeId: String, date: LocalDate, meal: MealKind, servings: Double) = viewModelScope.launch {
        close()
        plan.addRecipe(recipeId, date, meal, servings)?.let { events.send(AddedToPlan(date, meal, it)) }
    }

    fun undo(undo: PlanUndo) = viewModelScope.launch { plan.undo(undo) }
}

/** The sheet over the recipe's page, and its snackbar with Undo. */
@Composable
fun AddToPlanLayer(id: String, title: String, servings: Double, viewModel: AddToPlanViewModel, snackbar: SnackbarHostState) {
    val days by viewModel.days.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    LaunchedEffect(viewModel) {
        viewModel.event.collect { added ->
            launch {
                val locale = resources.configuration.locales[0]
                val result = snackbar.showSnackbar(
                    resources.getString(R.string.plan_added_to, resources.getString(mealName(added.meal)), PlanDates.heading(added.date, locale)),
                    actionLabel = resources.getString(R.string.action_undo),
                    duration = SnackbarDuration.Long,
                )
                if (result == SnackbarResult.ActionPerformed) viewModel.undo(added.undo)
            }
        }
    }
    if (days.isEmpty()) return
    PlanSheetFrame(viewModel::close) { AddToPlanContent(title, servings, days) { date, meal -> viewModel.add(id, date, meal, servings) } }
}

@Composable
internal fun AddToPlanContent(title: String, servings: Double, days: List<PlanDay>, onAdd: (LocalDate, MealKind) -> Unit) {
    val today = days.first().date
    // The first day with a meal to plan, and that meal; otherwise dinner today.
    val first = days.firstOrNull { it.open.isNotEmpty() }
    var date by rememberSaveable { mutableStateOf(first?.date ?: today) }
    var meal by rememberSaveable { mutableStateOf(first?.open?.first() ?: MealKind.DINNER) }
    SheetColumn(stringResource(R.string.plan_add_recipe), stringResource(R.string.plan_two, title, servingsText(servings))) {
        DayChips(days.map { it.date }, listOf(date), today, onPick = { date = it })
        MealChips(meal, onPick = { meal = it })
        val there = days.firstOrNull { it.date == date }?.meals.orEmpty().filter { it.meal == meal && it.state == PlanEntryState.PLANNED }
        if (there.isNotEmpty()) {
            val names = android.icu.text.ListFormatter.getInstance(LocalConfiguration.current.locales[0]).format(there.map { it.title })
            Muted(stringResource(R.string.plan_already, names))
        }
        if (servings > 1) Muted(stringResource(R.string.plan_add_note))
        PlanButton(stringResource(R.string.plan_add_confirm)) { onAdd(date, meal) }
    }
}
