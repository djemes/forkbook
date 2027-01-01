package app.forkbook.ui.cooking

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.model.Rating
import app.forkbook.core.model.TimerState
import app.forkbook.core.model.UnitSystem
import app.forkbook.ui.common.ScreenEntrance
import kotlinx.coroutines.launch

data class CookingActions(
    val onBack: () -> Unit = {},
    val onPage: (Int) -> Unit = {},
    val onServings: (Double) -> Unit = {},
    /** Null goes back to the Settings default. */
    val onUnits: (UnitSystem?) -> Unit = {},
    val onCheck: (String, Boolean) -> Unit = { _, _ -> },
    /** A tap on a duration: the way Settings › Cooking says. */
    val onTimer: (TimerRequest) -> Unit = {},
    /** From a duration's options, whatever the default. */
    val onTimerHere: (TimerRequest) -> Unit = {},
    val onTimerInClock: (TimerRequest) -> Unit = {},
    val timers: TimerActions = TimerActions(),
    val onFixRingProblem: () -> Unit = {},
    val onDone: (String) -> Unit = {},
    /** "How was it?" after Done cooking (LIB-9); null takes the rating back. */
    val onRate: (Rating?) -> Unit = {},
)

/**
 * Cooking mode, Forkbook's bold element (planning/DESIGN.md §8): "Before you start", one step at a time with dragging
 * that follows the finger, then the finish. From [TWO_PANE_WIDTH] the ingredients and timers sit beside the step.
 */
@Composable
fun CookingScreen(
    state: CookingUiState,
    actions: CookingActions,
    ringProblem: RingProblem?,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    fixedNow: Long? = null,
    video: CookingVideo? = null,
) {
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.safeDrawingPadding()) {
            when {
                state.recipe != null -> ScreenEntrance { CookingBody(state, actions, ringProblem, fixedNow, video, snackbar) }
                state.loaded -> Column(Modifier.fillMaxSize()) {
                    IconButton(onClick = actions.onBack) { Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.action_back)) }
                    Text(
                        stringResource(R.string.recipe_not_found),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp),
                    )
                }
                // Shown from the first frame while the steps are worked out, in the top row's place, so it never looks frozen.
                else -> Loading(actions.onBack)
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
@Suppress("LongParameterList") // The screen's state, what it asks for, and its video.
private fun CookingBody(
    state: CookingUiState,
    actions: CookingActions,
    ringProblem: RingProblem?,
    fixedNow: Long?,
    video: CookingVideo?,
    snackbar: SnackbarHostState,
) {
    val pager = rememberPagerState(initialPage = state.page.coerceIn(0, state.lastPage)) { state.lastPage + 1 }
    val scope = rememberCoroutineScope()
    var showIngredients by rememberSaveable { mutableStateOf(false) }
    var showSteps by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect(actions.onPage) }
    val goTo: (Int) -> Unit = { page -> scope.launch { pager.animateScrollToPage(page) } }
    // A timer starts ringing: the video pauses, so the alarm is what's heard (Phase 8.16, owner's choice).
    val ringing = state.timers.any { it.state == TimerState.RINGING }
    LaunchedEffect(ringing) { if (ringing) video?.pause() }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val twoPanes = maxWidth >= TWO_PANE_WIDTH
        Column(Modifier.fillMaxSize()) {
            TopRow(state, pager.currentPage, twoPanes, actions.onBack, { showSteps = true }, { showIngredients = true }) {
                video?.let { VideoButton(it, snackbar) }
            }
            Row(Modifier.weight(1f)) {
                Column(Modifier.weight(if (twoPanes) STEP_WEIGHT else 1f)) {
                    BoxWithConstraints(Modifier.weight(1f)) {
                        // The floating video rests in room the steps leave free, never over them (Phase 8.16).
                        val (above, below) = if (twoPanes) 0.dp to 0.dp else videoReserve(video, maxWidth)
                        HorizontalPager(pager, beyondViewportPageCount = 1, modifier = Modifier.fillMaxSize().padding(top = above, bottom = below)) { page ->
                            when (page) {
                                0 -> BeforeYouStart(state, actions, showIngredients = !twoPanes)
                                state.lastPage -> Finish(state, actions)
                                else -> StepPage(state, state.content.steps[page - 1], actions)
                            }
                        }
                        if (!twoPanes && video != null) FloatingVideo(video, snackbar)
                    }
                    if (!twoPanes) {
                        TimerTray(
                            state.timers,
                            actions.timers,
                            ringProblem,
                            actions.onFixRingProblem,
                            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            fixedNow = fixedNow,
                        )
                    }
                    BottomRow(state, pager, goTo)
                }
                if (twoPanes) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.weight(SIDE_WEIGHT).verticalScroll(rememberScrollState()).padding(end = 24.dp, bottom = 16.dp),
                    ) {
                        video?.let { DockedVideo(it, snackbar) }
                        TimerTray(state.timers, actions.timers, ringProblem, actions.onFixRingProblem, large = true, fixedNow = fixedNow)
                        UnitsChips(state, actions.onUnits)
                        IngredientChecklist(state, actions.onCheck)
                    }
                }
            }
        }
    }

    if (showIngredients) {
        ModalBottomSheet(onDismissRequest = { showIngredients = false }) {
            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            ) {
                Text(stringResource(R.string.recipe_ingredients), style = MaterialTheme.typography.titleLarge)
                UnitsChips(state, actions.onUnits)
                IngredientChecklist(state, actions.onCheck)
            }
        }
    }
    if (showSteps) {
        ModalBottomSheet(onDismissRequest = { showSteps = false }) {
            StepOverview(state) { page ->
                showSteps = false
                goTo(page)
            }
        }
    }
}

/** The top row's shape with a moving line where the step progress goes (8.7). */
@Composable
private fun Loading(onBack: () -> Unit) {
    val loading = stringResource(R.string.cooking_loading)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)) {
        IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.action_back)) }
        LinearProgressIndicator(
            Modifier
                .weight(1f)
                .padding(start = 8.dp, end = 16.dp)
                .semantics { contentDescription = loading },
        )
    }
}

/** Back and the step progress, and nothing else (planning/DESIGN.md §8). Tapping the progress opens the overview (CK-1). */
@Composable
@Suppress("LongParameterList") // Back, the progress, and the buttons beside it.
private fun TopRow(
    state: CookingUiState,
    page: Int,
    twoPanes: Boolean,
    onBack: () -> Unit,
    onSteps: () -> Unit,
    onIngredients: () -> Unit,
    extra: @Composable () -> Unit = {},
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)) {
        IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.action_back)) }
        val title = pageTitle(state, page)
        val showSteps = stringResource(R.string.cooking_show_steps)
        Column(
            Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClickLabel = showSteps, onClick = onSteps)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            LinearProgressIndicator(
                progress = { page.toFloat() / state.lastPage.coerceAtLeast(1) },
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = title },
            )
        }
        extra()
        if (!twoPanes) {
            IconButton(onClick = onIngredients) { Icon(painterResource(R.drawable.ic_checklist), stringResource(R.string.recipe_ingredients)) }
        }
    }
}

@Composable
private fun pageTitle(state: CookingUiState, page: Int): String = when (page) {
    0 -> stringResource(R.string.cooking_before_title)
    state.lastPage -> stringResource(R.string.cooking_finish_title)
    else -> stringResource(R.string.cooking_step_of, page, state.stepCount)
}

@Composable
private fun BottomRow(state: CookingUiState, pager: PagerState, goTo: (Int) -> Unit) {
    val page = pager.currentPage
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        if (page > 0) {
            OutlinedButton(onClick = { goTo(page - 1) }, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) { Text(stringResource(R.string.cooking_previous)) }
        }
        if (page < state.lastPage) {
            Button(onClick = { goTo(page + 1) }, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) {
                val next = when (page) {
                    0 -> R.string.cooking_start_steps
                    state.stepCount -> R.string.cooking_to_finish
                    else -> R.string.cooking_next
                }
                Text(stringResource(next))
            }
        }
    }
}

/** Every step at a glance; a tap goes there (CK-1). */
@Composable
private fun StepOverview(state: CookingUiState, onOpen: (Int) -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)) {
            Text(stringResource(R.string.recipe_steps), style = MaterialTheme.typography.titleLarge)
        }
        OverviewRow(stringResource(R.string.cooking_before_title), null) { onOpen(0) }
        state.recipe?.steps?.forEachIndexed { index, step ->
            OverviewRow(stringResource(R.string.cooking_step_label, index + 1), step.text) { onOpen(index + 1) }
        }
        OverviewRow(stringResource(R.string.cooking_finish_title), null) { onOpen(state.lastPage) }
    }
}

@Composable
private fun OverviewRow(title: String, text: String?, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = text?.let { { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis) } },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick),
    )
}

internal val TWO_PANE_WIDTH = 720.dp
private const val STEP_WEIGHT = 3f
private const val SIDE_WEIGHT = 2f
