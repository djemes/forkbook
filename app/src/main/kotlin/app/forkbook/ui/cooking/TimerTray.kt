package app.forkbook.ui.cooking

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.domain.timer.TimerRules
import app.forkbook.core.model.KitchenTimer
import app.forkbook.core.model.TimerState
import app.forkbook.ui.format.Formats
import app.forkbook.ui.format.clockFormatter
import app.forkbook.ui.format.formatEpoch
import app.forkbook.ui.help.HelpEntry
import app.forkbook.ui.help.HelpLink
import app.forkbook.ui.theme.TimerCountdown
import app.forkbook.ui.theme.TimerCountdownLarge
import kotlinx.coroutines.delay

/** What a tray's buttons do. */
data class TimerActions(
    val onPause: (String) -> Unit = {},
    val onResume: (String) -> Unit = {},
    val onAddMinute: (String) -> Unit = {},
    val onRemove: (String) -> Unit = {},
)

/** Why a timer may not ring as it should, said in the tray (`planning/ARCHITECTURE.md` §8). */
enum class RingProblem { NOTIFICATIONS_OFF, MAY_RING_LATE }

/** The clock, once a second while something counts down. */
@Composable
private fun rememberNow(timers: List<KitchenTimer>): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val ticking = timers.any { it.state == TimerState.RUNNING }
    LaunchedEffect(ticking, timers) {
        now = System.currentTimeMillis()
        while (ticking) {
            delay(TICK_MS - now % TICK_MS)
            now = System.currentTimeMillis()
        }
    }
    return now
}

/**
 * Every timer, on every recipe (CK-5): name, time left, pause, +1 min, cancel. [large] is the side pane's countdown,
 * the cooking role in planning/DESIGN.md §3; along a phone's bottom it's smaller, so the step stays in view.
 * [fixedNow] holds the clock still for screenshots.
 */
@Composable
fun TimerTray(
    timers: List<KitchenTimer>,
    actions: TimerActions,
    problem: RingProblem?,
    onFixProblem: () -> Unit,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    fixedNow: Long? = null,
) {
    if (timers.isEmpty()) return
    val now = fixedNow ?: rememberNow(timers)
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth().then(if (large) Modifier else Modifier.heightIn(max = TRAY_MAX_HEIGHT).verticalScroll(rememberScrollState())),
    ) {
        problem?.let { ProblemNote(it, onFixProblem) }
        timers.forEach { TimerRow(it, now, actions, large) }
    }
}

@Composable
private fun ProblemNote(problem: RingProblem, onFix: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(CORNER))
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(
            stringResource(if (problem == RingProblem.NOTIFICATIONS_OFF) R.string.timer_notifications_off else R.string.timer_may_ring_late),
            style = MaterialTheme.typography.bodyMedium,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onFix, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(if (problem == RingProblem.NOTIFICATIONS_OFF) R.string.timer_turn_on else R.string.timer_allow))
            }
            HelpLink(HelpEntry.TIMER_RING)
        }
    }
}

@Composable
private fun TimerRow(timer: KitchenTimer, now: Long, actions: TimerActions, large: Boolean) {
    val colors = MaterialTheme.colorScheme
    val ringing = timer.state == TimerState.RINGING
    // A finished timer is tomato, never the error color: finishing isn't a mistake (planning/DESIGN.md §8).
    val container = if (ringing) colors.primary else colors.surfaceContainerHigh
    val content = if (ringing) colors.onPrimary else colors.onSurface
    val wide = LocalDensity.current.fontScale <= WIDE_ROW_FONT_SCALE && !large
    CompositionLocalProvider(LocalContentColor provides content) {
        val buttons: @Composable () -> Unit = { TimerButtons(timer, actions, ringing) }
        val row = Modifier
            .fillMaxWidth()
            .background(container, RoundedCornerShape(CORNER))
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 4.dp)
            .then(if (ringing) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier)
        // The name is a caption above; the buttons sit centred on the countdown's line, not on name and countdown together.
        Column(row) {
            TimerLabel(timer, ringing)
            if (wide) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TimerValue(timer, now, large, Modifier.weight(1f))
                    buttons()
                }
            } else {
                TimerValue(timer, now, large, Modifier.fillMaxWidth().padding(end = 12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) { buttons() }
            }
        }
    }
}

/** The timer's name, with "Paused" after it while paused. */
@Composable
private fun TimerLabel(timer: KitchenTimer, ringing: Boolean) {
    val typography = MaterialTheme.typography
    val quiet = if (ringing) LocalContentColor.current else MaterialTheme.colorScheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 12.dp)) {
        Text(
            timer.label,
            style = typography.titleSmall,
            color = quiet,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (timer.state == TimerState.PAUSED) {
            Text(stringResource(R.string.timer_paused_state), style = typography.labelLarge, color = quiet, maxLines = 1, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

@Composable
private fun TimerValue(timer: KitchenTimer, now: Long, large: Boolean, modifier: Modifier) {
    val locale = LocalConfiguration.current.locales[0]
    val typography = MaterialTheme.typography
    val time: TextStyle = if (large) TimerCountdownLarge else TimerCountdown
    when (timer.state) {
        TimerState.RUNNING -> Text(Formats.countdown(TimerRules.timeLeft(timer, now), locale), style = time, modifier = modifier)
        TimerState.PAUSED -> Text(
            Formats.countdown(TimerRules.timeLeft(timer, now), locale),
            style = time,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier,
        )
        TimerState.RINGING -> Text(stringResource(R.string.timer_time_up), style = time, modifier = modifier)
        TimerState.DONE -> Text(
            stringResource(R.string.timer_finished_at, clockFormatter().formatEpoch(timer.endsAt ?: 0L)),
            style = typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier,
        )
    }
}

@Composable
private fun TimerButtons(timer: KitchenTimer, actions: TimerActions, ringing: Boolean) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        when (timer.state) {
            TimerState.RUNNING -> Tap(R.drawable.ic_pause, stringResource(R.string.timer_pause_named, timer.label)) { actions.onPause(timer.id) }
            TimerState.PAUSED -> Tap(R.drawable.ic_play_arrow, stringResource(R.string.timer_resume_named, timer.label)) { actions.onResume(timer.id) }
            TimerState.RINGING, TimerState.DONE -> Unit
        }
        if (timer.state != TimerState.DONE) {
            TextButton(
                onClick = { actions.onAddMinute(timer.id) },
                colors = if (ringing) ButtonDefaults.textButtonColors(contentColor = colors.onPrimary) else ButtonDefaults.textButtonColors(),
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.timer_add_one_minute)) }
        }
        if (ringing) {
            FilledTonalButton(onClick = { actions.onRemove(timer.id) }, modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 4.dp)) {
                Text(stringResource(R.string.timer_stop_action))
            }
        } else {
            Tap(R.drawable.ic_close, stringResource(R.string.timer_cancel_named, timer.label)) { actions.onRemove(timer.id) }
        }
    }
}

@Composable
private fun Tap(icon: Int, description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) { Icon(painterResource(icon), description) }
}

private const val TICK_MS = 1_000L
private const val WIDE_ROW_FONT_SCALE = 1.3f
private val TRAY_MAX_HEIGHT = 260.dp
private val CORNER = 20.dp
