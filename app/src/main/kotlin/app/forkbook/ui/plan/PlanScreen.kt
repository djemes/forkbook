package app.forkbook.ui.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.R
import app.forkbook.core.model.MealKind
import app.forkbook.core.model.PlannedCook
import app.forkbook.core.model.PlannedMeal
import app.forkbook.core.model.TasteRule
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Where the plan leads. */
data class PlanNav(
    val back: () -> Unit = {},
    val openRecipe: (String) -> Unit = {},
    /** A recipe's cooking mode, at the servings planned. */
    val startCooking: (String, Double) -> Unit = { _, _ -> },
    val settings: () -> Unit = {},
)

/** What the week's page can ask for. */
data class PlanPageActions(
    val onBack: () -> Unit = {},
    val onPrevious: () -> Unit = {},
    val onNext: () -> Unit = {},
    val onCopyLastWeek: () -> Unit = {},
    val onClearWeek: () -> Unit = {},
    val onFill: () -> Unit = {},
    /** The answer to what Forkbook asks about taste. */
    val onAnswer: (TasteRule, Boolean) -> Unit = { _, _ -> },
    val onShopping: () -> Unit = {},
    val onSettings: () -> Unit = {},
    val onMeal: (PlannedMeal) -> Unit = {},
    val onCook: (PlannedCook) -> Unit = {},
    /** A day's +, or an empty meal. */
    val onAdd: (LocalDate, MealKind?) -> Unit = { _, _ -> },
    /** What to cook ahead on a prep day. */
    val onPrep: (LocalDate) -> Unit = {},
    /** A swipe: this meal only, with Undo. */
    val onRemove: (PlannedMeal) -> Unit = {},
)

@Composable
fun PlanRoute(
    nav: PlanNav,
    viewModel: PlanViewModel = hiltViewModel(),
    planning: MealPlanningViewModel = hiltViewModel(),
    suggest: SuggestViewModel = hiltViewModel(),
) {
    val week by viewModel.state.collectAsStateWithLifecycle()
    val checks by suggest.checks.collectAsStateWithLifecycle()
    val question by suggest.question.collectAsStateWithLifecycle()
    val state = remember(week, checks, question) { week.copy(checks = checks, question = question) }
    val setup by planning.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    var sheet by rememberSaveable { mutableStateOf<PlanSheet?>(null) }
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose { }
    }
    LaunchedEffect(viewModel, suggest) {
        merge(viewModel.event, suggest.event).collect { event ->
            snackbar.currentSnackbarData?.dismiss()
            launch {
                val message = event.message(resources, resources.configuration.locales[0])
                if (event.undo == null && event.takeBack == null) {
                    snackbar.showSnackbar(message)
                } else {
                    val result = snackbar.showSnackbar(message, actionLabel = resources.getString(R.string.action_undo), duration = SnackbarDuration.Long)
                    if (result != SnackbarResult.ActionPerformed) return@launch
                    event.undo?.let { viewModel.undo(it) }
                    event.takeBack?.invoke()
                }
            }
        }
    }
    if (!state.loaded || !setup.loaded) return
    if (!state.setUp) {
        PlanSetupScreen(setup, planning.actions, onFinish = { planning.finishSetup() }, onClose = nav.back)
        return
    }
    PlanScreen(
        state,
        PlanPageActions(
            onBack = nav.back,
            onPrevious = viewModel::previousWeek,
            onNext = viewModel::nextWeek,
            onCopyLastWeek = { viewModel.copyLastWeek() },
            onClearWeek = { viewModel.clearWeek() },
            onFill = { sheet = PlanSheet.Fill },
            onAnswer = { rule, yes -> suggest.answer(rule, yes) },
            onShopping = { viewModel.openShopping() },
            onSettings = nav.settings,
            onMeal = { sheet = PlanSheet.Meal(it.id) },
            onCook = { sheet = PlanSheet.Cook(it.id) },
            onAdd = { date, meal -> sheet = PlanSheet.Add(date, meal) },
            onPrep = { sheet = PlanSheet.Pick(it, MealKind.DINNER, ahead = true) },
            onRemove = { viewModel.remove(it, withRest = false) },
        ),
        snackbar,
    )
    PlanSheets(sheet, state, viewModel, suggest, nav, onSheet = { sheet = it })
}

/** One week of the plan (PLAN-3): a section per day, today first; on a wide window in landscape, seven columns. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanScreen(state: PlanUiState, actions: PlanPageActions, snackbar: SnackbarHostState = remember { SnackbarHostState() }) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nav_plan)) },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) { Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.action_back)) }
                },
                actions = {
                    IconButton(onClick = actions.onShopping) { Icon(painterResource(R.drawable.ic_add_shopping_cart), stringResource(R.string.plan_shop_title)) }
                    WeekMenu(state, actions)
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        BoxWithConstraints(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            // Seven columns only where a title still fits in one: never at a large font.
            val columns = maxWidth >= COLUMNS_WIDTH && maxWidth > maxHeight && LocalDensity.current.fontScale <= COLUMNS_FONT
            if (columns) WeekColumns(state, actions) else WeekList(state, actions)
        }
    }
}

@Composable
private fun WeekMenu(state: PlanUiState, actions: PlanPageActions) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(painterResource(R.drawable.ic_more_vert), stringResource(R.string.action_more)) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            val item: @Composable (String, Boolean, () -> Unit) -> Unit = { text, enabled, onClick ->
                DropdownMenuItem(text = { Text(text) }, enabled = enabled, onClick = { open = false; onClick() })
            }
            // Also with every meal planned: the sheet says there's nothing to fill.
            item(stringResource(R.string.plan_fill), state.end >= state.today, actions.onFill)
            item(stringResource(R.string.plan_copy_last), state.canCopy, actions.onCopyLastWeek)
            item(stringResource(R.string.plan_clear), state.canClear, actions.onClearWeek)
            item(stringResource(R.string.settings_planning), true, actions.onSettings)
        }
    }
}

@Composable
private fun WeekList(state: PlanUiState, actions: PlanPageActions) {
    var earlierShown by rememberSaveable { mutableStateOf(false) }
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.widthIn(max = MAX_WIDTH).fillMaxSize(),
    ) {
        item(key = "range") { WeekRange(state, actions) }
        state.question?.let { rule -> item(key = "question") { TasteQuestion(rule, onAnswer = { actions.onAnswer(rule, it) }) } }
        if (!state.anyPlanned) item(key = "hint") { Hint(state, actions.onFill) }
        if (state.leftovers.isNotEmpty()) item(key = "leftovers") { LeftoverStrip(state, actions.onCook) }
        if (state.earlier.isNotEmpty()) {
            item(key = "earlier") { FoldRow(stringResource(R.string.plan_earlier), earlierShown) { earlierShown = !earlierShown } }
            if (earlierShown) items(state.earlier, key = { it.date.toString() }) { DaySection(it, state, actions, Modifier.animateItem()) }
        }
        items(state.shown, key = { it.date.toString() }) { DaySection(it, state, actions, Modifier.animateItem()) }
    }
}

@Composable
private fun WeekColumns(state: PlanUiState, actions: PlanPageActions) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        WeekRange(state, actions)
        state.question?.let { rule -> TasteQuestion(rule, onAnswer = { actions.onAnswer(rule, it) }) }
        if (!state.anyPlanned) Hint(state, actions.onFill)
        if (state.leftovers.isNotEmpty()) LeftoverStrip(state, actions.onCook)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().weight(1f)) {
            state.days.forEach { day ->
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
                    DaySection(day, state, actions, narrow = true)
                }
            }
        }
    }
}

/** Forkcast's week range with its arrows (the Weekly check-in). */
@Composable
private fun WeekRange(state: PlanUiState, actions: PlanPageActions) {
    val locale = LocalConfiguration.current.locales[0]
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        IconButton(onClick = actions.onPrevious) { Icon(painterResource(R.drawable.ic_chevron_left), stringResource(R.string.plan_week_previous)) }
        Text(
            stringResource(R.string.plan_week_range, PlanDates.short(state.start, state.today, locale), PlanDates.short(state.end, state.today, locale)),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        IconButton(onClick = actions.onNext) { Icon(painterResource(R.drawable.ic_chevron_right), stringResource(R.string.plan_week_next)) }
    }
}

@Composable
private fun Hint(state: PlanUiState, onFill: () -> Unit) {
    Column {
        Muted(stringResource(if (state.end < state.today) R.string.plan_empty_past else R.string.plan_empty), Modifier.heightIn(min = 24.dp))
        if (state.canFill) TextButton(onClick = onFill, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.plan_fill)) }
    }
}

private val MAX_WIDTH = 720.dp
private val COLUMNS_WIDTH = 840.dp
private const val COLUMNS_FONT = 1.3f
