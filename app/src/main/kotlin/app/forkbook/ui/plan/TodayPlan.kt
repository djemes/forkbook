package app.forkbook.ui.plan

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.R
import app.forkbook.core.data.Clock
import app.forkbook.core.data.plan.PlanRepository
import app.forkbook.core.data.plan.PlanSuggester
import app.forkbook.core.data.plan.PlanUpkeep
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.data.today
import app.forkbook.core.domain.plan.Leftovers
import app.forkbook.core.domain.plan.PlanDay
import app.forkbook.core.domain.plan.PlanMath
import app.forkbook.core.domain.plan.PlanWeeks
import app.forkbook.core.domain.taste.RecipeCheck
import app.forkbook.core.model.CookState
import app.forkbook.core.model.MealKind
import app.forkbook.core.model.PlanEntryKind
import app.forkbook.core.model.PlanEntryState
import app.forkbook.core.model.PlannedCook
import app.forkbook.core.model.PlannedMeal
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

/** What the Library says about today (PLAN-6): its meals, what's still to cook, and a planned meal with nothing in it yet. */
data class TodayPlan(
    val meals: List<PlannedMeal> = emptyList(),
    val toCook: PlannedCook? = null,
    val open: MealKind? = null,
    /** Recipes against the diet style and "Never use" foods, by ID. */
    val checks: Map<String, RecipeCheck> = emptyMap(),
) {
    val isEmpty: Boolean get() = meals.isEmpty() && open == null

    companion object {
        /**
         * [week] is the week around today. An open meal is only worth a card to someone planning this week: otherwise it
         * would ask every day. Fixed meals aren't Forkbook's to remind about.
         */
        fun of(today: PlanDay, week: List<PlanDay>, all: List<PlannedMeal>): TodayPlan {
            val meals = today.meals.filter { it.kind != PlanEntryKind.FIXED && it.state == PlanEntryState.PLANNED }
            val planning = week.any { day -> day.meals.any { it.kind != PlanEntryKind.FIXED } }
            val cooks = meals.filter { Leftovers.isFirst(it, all) }.mapNotNull { it.cook } + today.batches
            return TodayPlan(meals, cooks.firstOrNull { it.state == CookState.PLANNED && it.recipe != null }, today.open.firstOrNull().takeIf { planning })
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TodayPlanViewModel @Inject constructor(
    plan: PlanRepository,
    private val upkeep: PlanUpkeep,
    settings: SettingsRepository,
    suggester: PlanSuggester,
    private val clock: Clock,
) : ViewModel() {
    private val today = MutableStateFlow(clock.today())

    /** Null when there's nothing to say, and until the plan has been set up. */
    val state: StateFlow<TodayPlan?> = today.flatMapLatest { now ->
        val start = PlanWeeks.start(now, Locale.getDefault())
        combine(plan.observe(start), settings.settings, suggester.checks) { data, set, checks ->
            if (!set.planning.setUp) return@combine null
            val week = data.days(start, PlanMath.DAYS_IN_WEEK.toInt(), now)
            TodayPlan.of(week.first { it.date == now }, week, data.meals).copy(checks = checks).takeIf { !it.isEmpty }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    /** The day may have changed while the app was away. */
    fun refresh() {
        today.value = clock.today()
        viewModelScope.launch { upkeep.settle() }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

/** Today's card on the Library: a tap opens the plan, and Start cooking goes straight there. */
@Composable
fun TodayPlanCard(today: TodayPlan, onPlan: () -> Unit, onStartCooking: (PlannedCook) -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(role = Role.Button, onClick = onPlan)
            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
    ) {
        Text(stringResource(R.string.plan_today_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        today.meals.forEach { meal ->
            Column(Modifier.padding(end = 8.dp)) {
                Text(stringResource(mealName(meal.meal)), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Text(meal.title, style = MaterialTheme.typography.titleSmall)
                mealNumbers(meal)?.let { Muted(it) }
                CheckWarning(today.checks[meal.cook?.recipeId])
            }
        }
        today.open?.let { Muted(stringResource(R.string.plan_today_open, stringResource(mealName(it)))) }
        FlowRow(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = onPlan) { Text(stringResource(R.string.plan_open)) }
            today.toCook?.let { cook -> TextButton(onClick = { onStartCooking(cook) }) { Text(stringResource(R.string.cooking_start)) } }
        }
    }
}
