package app.forkbook.ui.plan

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.R
import app.forkbook.core.domain.plan.BudgetFloor
import app.forkbook.core.model.FixedMeal
import app.forkbook.core.model.MealKind
import app.forkbook.core.model.NutrientKey
import app.forkbook.ui.common.AdvancedSection
import app.forkbook.ui.format.Formats
import app.forkbook.ui.nutrition.amountText
import app.forkbook.ui.settings.MAX_FORM_WIDTH
import app.forkbook.ui.settings.SettingsScaffold
import kotlinx.coroutines.launch

@Composable
fun MealPlanningRoute(onBack: () -> Unit, viewModel: MealPlanningViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    if (!state.loaded) return
    MealPlanningScreen(
        state,
        viewModel.actions.copy(
            onDeleteFixed = { meal ->
                viewModel.actions.onDeleteFixed(meal)
                scope.launch {
                    val result = snackbar.showSnackbar(
                        resources.getString(R.string.plan_removed, meal.name),
                        actionLabel = resources.getString(R.string.action_undo),
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) viewModel.actions.onSaveFixed(meal)
                }
            },
        ),
        onBack,
        snackbar,
    )
}

/** Settings › Meal planning (PLAN-1, PLAN-2): which meals to plan, the fixed ones, and the daily budget. */
@Composable
fun MealPlanningScreen(state: PlanningUiState, actions: PlanningActions, onBack: () -> Unit, snackbar: SnackbarHostState? = null) {
    SettingsScaffold(title = stringResource(R.string.settings_planning), onBack = onBack, snackbarHostState = snackbar) {
        Section(R.string.planning_meals)
        MealDays(state, actions)
        Section(R.string.planning_fixed)
        FixedMeals(state, actions)
        Section(R.string.planning_budget)
        Budget(state, actions)
        AdvancedSection(Modifier.padding(top = 8.dp)) { Shares(state, actions) }
        Muted(stringResource(R.string.not_medical_advice), Modifier.padding(16.dp))
    }
}

/** The plan's first use: the same three choices, one at a time in the first run's layout. Skip leaves the rest as it is. */
@Composable
fun PlanSetupScreen(state: PlanningUiState, actions: PlanningActions, onFinish: () -> Unit, onClose: () -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    BackHandler(enabled = step > 0) { step-- }
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.statusBarsPadding().navigationBarsPadding()) {
            Column(Modifier.widthIn(max = MAX_FORM_WIDTH).fillMaxWidth().weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                    IconButton(onClick = { if (step > 0) step-- else onClose() }) { Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.action_back)) }
                    val progress = stringResource(R.string.onboarding_step_of, step + 1, SETUP_STEPS)
                    LinearProgressIndicator(
                        progress = { (step + 1f) / SETUP_STEPS },
                        modifier = Modifier.weight(1f).semantics { contentDescription = progress },
                    )
                    TextButton(onClick = onFinish) { Text(stringResource(R.string.planning_skip)) }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (step) {
                        0 -> {
                            SetupTitle(R.string.planning_setup_meals, R.string.planning_setup_meals_body)
                            MealDays(state, actions, hint = false)
                        }
                        1 -> {
                            SetupTitle(R.string.planning_setup_fixed, R.string.planning_fixed_hint)
                            FixedMeals(state, actions, hint = false)
                        }
                        else -> {
                            SetupTitle(R.string.planning_setup_budget, R.string.planning_budget_hint)
                            Budget(state, actions, hint = false)
                            Muted(stringResource(R.string.planning_setup_later), Modifier.padding(horizontal = 16.dp))
                            Muted(stringResource(R.string.not_medical_advice), Modifier.padding(horizontal = 16.dp))
                        }
                    }
                    Spacer(Modifier.heightIn(min = 8.dp))
                }
                Button(
                    onClick = { if (step < SETUP_STEPS - 1) step++ else onFinish() },
                    modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 56.dp),
                ) { Text(stringResource(R.string.action_continue)) }
            }
        }
    }
}

@Composable
private fun SetupTitle(title: Int, body: Int) {
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
        Text(stringResource(body), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Section(title: Int) {
    Text(
        stringResource(title),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp).semantics { heading() },
    )
}

/** Each meal and the days it's planned; a tap picks the days. */
@Composable
private fun MealDays(state: PlanningUiState, actions: PlanningActions, hint: Boolean = true) {
    var editing by rememberSaveable { mutableStateOf<MealKind?>(null) }
    if (hint) Muted(stringResource(R.string.planning_setup_meals_body), Modifier.padding(horizontal = 16.dp))
    state.slots.forEach { slot -> ChoiceRow(stringResource(mealName(slot.kind)), daysText(slot.plannedDays)) { editing = slot.kind } }
    editing?.let { kind ->
        DaysDialog(stringResource(mealName(kind)), state.slots.first { it.kind == kind }.plannedDays, onDismiss = { editing = null }) {
            editing = null
            actions.onDays(kind, it)
        }
    }
}

/** Meals Forkbook counts without planning them, like lunch at work. */
@Composable
private fun FixedMeals(state: PlanningUiState, actions: PlanningActions, hint: Boolean = true) {
    // An empty ID is a new one.
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    if (hint) Muted(stringResource(R.string.planning_fixed_hint), Modifier.padding(horizontal = 16.dp))
    state.fixed.forEach { meal -> ChoiceRow(meal.name, fixedText(meal)) { editing = meal.id } }
    TextButton(onClick = { editing = "" }, modifier = Modifier.padding(horizontal = 4.dp).heightIn(min = 48.dp)) { Text(stringResource(R.string.planning_fixed_add)) }
    editing?.let { id ->
        FixedMealSheet(
            state.fixed.firstOrNull { it.id == id },
            onDismiss = { editing = null },
            onSave = {
                editing = null
                actions.onSaveFixed(it)
            },
            onDelete = {
                editing = null
                actions.onDeleteFixed(it)
            },
        )
    }
}

/** "Lunch · Monday to Friday · ≈ 700 kcal". */
@Composable
private fun fixedText(meal: FixedMeal): String = stringResource(
    R.string.planning_fixed_row,
    stringResource(mealName(meal.meal)),
    daysText(meal.days),
    stringResource(R.string.plan_about, amountText(NutrientKey.ENERGY_KCAL, meal.kcal)),
)

@Composable
private fun Budget(state: PlanningUiState, actions: PlanningActions, hint: Boolean = true) {
    var editing by rememberSaveable { mutableStateOf<NutrientKey?>(null) }
    val budget = state.budget
    val none = stringResource(R.string.planning_not_set)
    if (hint) Muted(stringResource(R.string.planning_budget_hint), Modifier.padding(horizontal = 16.dp))
    ChoiceRow(stringResource(R.string.planning_budget), budget.kcal?.let { amountText(NutrientKey.ENERGY_KCAL, it) } ?: none) { editing = NutrientKey.ENERGY_KCAL }
    if (state.lowBudget) LowBudget(Modifier.padding(horizontal = 16.dp))
    if (state.leavesTooLittle) Warning(stringResource(R.string.planning_too_little), Modifier.padding(horizontal = 16.dp))
    ChoiceRow(
        stringResource(R.string.planning_protein),
        budget.proteinG?.let { stringResource(R.string.plan_room_protein, amountText(NutrientKey.PROTEIN_G, it)) } ?: none,
    ) { editing = NutrientKey.PROTEIN_G }
    editing?.let { key ->
        val energy = key == NutrientKey.ENERGY_KCAL
        AmountDialog(
            title = stringResource(if (energy) R.string.planning_budget else R.string.planning_protein),
            key = key,
            amount = if (energy) budget.kcal else budget.proteinG,
            range = if (energy) BudgetFloor.TYPED else BudgetFloor.TYPED_PROTEIN,
            onDismiss = { editing = null },
        ) {
            editing = null
            if (energy) actions.onBudget(it) else actions.onProtein(it)
        }
    }
}

/** How the day is shared between meals that are planned: only worth a visit with unusual meals. */
@Composable
private fun Shares(state: PlanningUiState, actions: PlanningActions) {
    val locale = LocalConfiguration.current.locales[0]
    var editing by rememberSaveable { mutableStateOf<MealKind?>(null) }
    val all = state.slots.sumOf { it.weight }.coerceAtLeast(1)
    Muted(stringResource(R.string.planning_shares_hint), Modifier.padding(horizontal = 16.dp))
    state.slots.forEach { slot ->
        ChoiceRow(stringResource(mealName(slot.kind)), Formats.percent(slot.weight.toDouble() / all, locale)) { editing = slot.kind }
    }
    editing?.let { kind ->
        ShareDialog(kind, state.slots.first { it.kind == kind }.weight, onDismiss = { editing = null }) {
            editing = null
            actions.onWeight(kind, it)
        }
    }
}

@Composable
private fun ChoiceRow(title: String, value: String, onClick: () -> Unit) {
    Column(
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Muted(value)
    }
}

private const val SETUP_STEPS = 3
