package app.forkbook.ui.plan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.core.data.Clock
import app.forkbook.core.data.plan.PlanSetup
import app.forkbook.core.data.plan.PlanSetupRepository
import app.forkbook.core.data.settings.PlanningSettings
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.data.today
import app.forkbook.core.domain.plan.BudgetFloor
import app.forkbook.core.domain.plan.DayBudget
import app.forkbook.core.domain.plan.FIRST_DAY
import app.forkbook.core.domain.plan.PlanMath
import app.forkbook.core.model.FixedMeal
import app.forkbook.core.model.MealKind
import app.forkbook.core.model.MealSlot
import app.forkbook.core.model.WeekDays
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PlanningUiState(
    val loaded: Boolean = false,
    val slots: List<MealSlot> = MealSlot.defaults(),
    val fixed: List<FixedMeal> = emptyList(),
    val budget: DayBudget = DayBudget(),
    /** Any Monday: which days fixed meals fall on is all that counts. */
    val monday: LocalDate = FIRST_DAY,
    val prepDays: WeekDays = WeekDays.NONE,
    /** What Swap and Fill my week go by: diet style, kitchen and cooking times (PLAN-15, PLAN-18). */
    val choices: PlanningSettings = PlanningSettings(),
) {
    val lowBudget: Boolean get() = BudgetFloor.warns(budget.kcal)

    /** The fixed meals of some day leave a planned meal hardly anything. */
    val leavesTooLittle: Boolean get() = PlanMath.leavesTooLittle(budget, slots, fixed, monday)
}

/** What the planning choices can ask for, in Settings and in the first-use steps. */
data class PlanningActions(
    val onDays: (MealKind, WeekDays) -> Unit = { _, _ -> },
    /** A meal's share of the day; null brings the default back. */
    val onWeight: (MealKind, Int?) -> Unit = { _, _ -> },
    val onSaveFixed: (FixedMeal) -> Unit = {},
    val onDeleteFixed: (FixedMeal) -> Unit = {},
    val onBudget: (Double?) -> Unit = {},
    val onProtein: (Double?) -> Unit = {},
    val onPrepDays: (WeekDays) -> Unit = {},
    /** A change to [PlanningUiState.choices]. */
    val onChoices: ((PlanningSettings) -> PlanningSettings) -> Unit = {},
    /** Opens "Your taste". */
    val onTaste: () -> Unit = {},
)

/** Settings › Meal planning, and the same choices the first time the plan opens (PLAN-1, PLAN-2). */
@HiltViewModel
class MealPlanningViewModel @Inject constructor(private val planning: PlanSetupRepository, private val settings: SettingsRepository, clock: Clock) : ViewModel() {
    private val monday = clock.today().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    val state: StateFlow<PlanningUiState> = combine(planning.setup, settings.settings) { setup: PlanSetup, set ->
        val p = set.planning
        PlanningUiState(true, setup.slots, setup.fixed, DayBudget(p.budgetKcal, p.proteinG), monday, WeekDays(p.prepDays), p)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), PlanningUiState())

    val actions = PlanningActions(
        onDays = { kind, days -> saveSlot(kind) { it.copy(plannedDays = days) } },
        onWeight = { kind, weight -> saveSlot(kind) { it.copy(weight = weight ?: MealSlot.default(kind).weight) } },
        onSaveFixed = { viewModelScope.launch { planning.saveFixed(it) } },
        onDeleteFixed = { viewModelScope.launch { planning.deleteFixed(it.id) } },
        onBudget = { kcal -> set { it.copy(budgetKcal = kcal) } },
        onProtein = { grams -> set { it.copy(proteinG = grams) } },
        onPrepDays = { days -> set { it.copy(prepDays = days.bits) } },
        onChoices = { change -> set(change) },
    )

    /** The first-use steps were finished or skipped: the plan opens from now on. */
    fun finishSetup() = set { it.copy(setUp = true) }

    private fun saveSlot(kind: MealKind, change: (MealSlot) -> MealSlot) {
        val slot = state.value.slots.firstOrNull { it.kind == kind } ?: MealSlot.default(kind)
        viewModelScope.launch { planning.saveSlot(change(slot)) }
    }

    private fun set(change: (PlanningSettings) -> PlanningSettings) {
        viewModelScope.launch { settings.update { it.copy(planning = change(it.planning)) } }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
