package app.forkbook.ui.cooking

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.AlarmClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.R
import app.forkbook.core.data.notify.Channel
import app.forkbook.core.data.timer.TimerEngine
import app.forkbook.core.model.TimerState
import app.forkbook.ui.common.notificationsAllowed
import app.forkbook.ui.common.openNotificationSettings
import app.forkbook.ui.video.PlayState
import app.forkbook.ui.video.VideoPlayback
import app.forkbook.ui.video.VideoViewModel
import app.forkbook.ui.video.rememberVideoUi
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Which sentence comes before Android's own screen. */
private enum class TimerAsk { NOTIFICATIONS, EXACT_ALARMS }

@Composable
fun CookingRoute(onBack: () -> Unit, viewModel: CookingViewModel = hiltViewModel(), videoModel: VideoViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // The recipe's video (Phase 8.16), the same session as on its page.
    val videoUi = rememberVideoUi(state.recipe?.videoUrl, videoModel)
    val video = rememberCookingVideo(
        videoUi,
        { url -> videoModel.session(url) { videoUi?.let(VideoPlayback::initial) ?: PlayState.READY } },
        videoModel::isOnline,
        MoveHint(videoModel::moveHintDue, videoModel::moveHintShown),
    )
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    KeepScreenOn(state.keepScreenOn)

    var notificationsOn by remember { mutableStateOf(notificationsAllowed(context)) }
    var canRingOnTime by remember { mutableStateOf(viewModel.canRingOnTime()) }
    LifecycleResumeEffect(Unit) {
        notificationsOn = notificationsAllowed(context)
        canRingOnTime = viewModel.canRingOnTime()
        onPauseOrDispose { }
    }

    var ask by remember { mutableStateOf<TimerAsk?>(null) }
    var waiting by remember { mutableStateOf<TimerRequest?>(null) }
    var lateIsFine by rememberSaveable { mutableStateOf(false) }

    fun afterNotifications(request: TimerRequest) {
        if (canRingOnTime || lateIsFine) {
            viewModel.startTimer(request)
        } else {
            waiting = request
            ask = TimerAsk.EXACT_ALARMS
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationsOn = notificationsAllowed(context)
        viewModel.notificationsAsked()
        waiting?.let(::afterNotifications)
    }

    /** Permissions in context, Forkcast's way: one plain sentence, then Android's dialog (`planning/ARCHITECTURE.md` §8). */
    fun startHere(request: TimerRequest) {
        if (!notificationsOn && !state.notificationsAsked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            waiting = request
            ask = TimerAsk.NOTIFICATIONS
        } else {
            afterNotifications(request)
        }
    }

    fun startInClock(request: TimerRequest) {
        if (ClockApp.start(context, request)) return
        scope.launch { snackbar.showSnackbar(resources.getString(R.string.timer_no_clock_app)) }
        startHere(request)
    }

    val ongoing = state.timers.any { it.state != TimerState.DONE }
    val problem = when {
        !ongoing -> null
        !notificationsOn -> RingProblem.NOTIFICATIONS_OFF
        !canRingOnTime -> RingProblem.MAY_RING_LATE
        else -> null
    }

    CookingScreen(
        state = state,
        ringProblem = problem,
        snackbar = snackbar,
        video = video,
        actions = CookingActions(
            onBack = onBack,
            onPage = viewModel::setPage,
            onServings = viewModel::setServings,
            onUnits = viewModel::setUnits,
            onCheck = viewModel::setChecked,
            onTimer = { if (state.useClockApp) startInClock(it) else startHere(it) },
            onTimerHere = ::startHere,
            onTimerInClock = ::startInClock,
            timers = TimerActions(
                onPause = { viewModel.onTimer(it, TimerEngine::pause) },
                onResume = { viewModel.onTimer(it, TimerEngine::resume) },
                onAddMinute = { viewModel.onTimer(it, TimerEngine::addMinute) },
                onRemove = { id ->
                    val timer = state.timers.firstOrNull { it.id == id }
                    viewModel.onTimer(id, TimerEngine::remove)
                    // Stop on a ringing timer and clearing a finished one have nothing to bring back.
                    if (timer != null && timer.state in setOf(TimerState.RUNNING, TimerState.PAUSED)) {
                        scope.launch {
                            snackbar.currentSnackbarData?.dismiss()
                            val result = snackbar.showSnackbar(
                                message = resources.getString(R.string.timer_cancelled, timer.label),
                                actionLabel = resources.getString(R.string.action_undo),
                                duration = SnackbarDuration.Long,
                            )
                            if (result == SnackbarResult.ActionPerformed) viewModel.restoreTimer(timer)
                        }
                    }
                },
            ),
            onFixRingProblem = {
                if (problem == RingProblem.NOTIFICATIONS_OFF) openNotificationSettings(context) else openExactAlarmSettings(context)
            },
            onRate = { viewModel.rate(it) },
            onDone = { note ->
                val date = LocalDate.now().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
                viewModel.done(note.takeIf { it.isNotEmpty() }?.let { resources.getString(R.string.cooking_note_line, date, it) }) { undo ->
                    scope.launch {
                        val result = snackbar.showSnackbar(
                            message = resources.getString(R.string.cooking_unpinned),
                            actionLabel = resources.getString(R.string.action_undo),
                            duration = SnackbarDuration.Long,
                        )
                        if (result == SnackbarResult.ActionPerformed) undo()
                    }
                }
            },
        ),
    )

    when (ask) {
        TimerAsk.NOTIFICATIONS -> AlertDialog(
            onDismissRequest = {
                ask = null
                waiting = null
            },
            text = { Text(stringResource(R.string.timer_ask_notifications)) },
            confirmButton = {
                TextButton(onClick = {
                    ask = null
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }) { Text(stringResource(R.string.action_continue)) }
            },
        )
        TimerAsk.EXACT_ALARMS -> {
            val done: () -> Unit = {
                ask = null
                waiting = null
            }
            AlertDialog(
                onDismissRequest = done,
                text = {
                    Column {
                        Text(stringResource(R.string.timer_ask_exact))
                        TextButton(
                            onClick = {
                                waiting?.let(::startInClock)
                                done()
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text(stringResource(R.string.cooking_timer_use_clock)) }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        // The alarm is set again by itself when the access changes (TimerRecoveryReceiver).
                        waiting?.let(viewModel::startTimer)
                        openExactAlarmSettings(context)
                        done()
                    }) { Text(stringResource(R.string.timer_allow)) }
                },
                dismissButton = {
                    TextButton(onClick = {
                        lateIsFine = true
                        waiting?.let(viewModel::startTimer)
                        done()
                    }) { Text(stringResource(R.string.timer_ring_late_ok)) }
                },
            )
        }
        null -> Unit
    }
}

/** Only while cooking mode is open (CK-9): leaving the page clears it. */
@Composable
private fun KeepScreenOn(on: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, on) {
        view.keepScreenOn = on
        onDispose { view.keepScreenOn = false }
    }
}

/** Hands a timer to the phone's clock (CK-6). */
object ClockApp {
    /** `AlarmClock.EXTRA_LENGTH`'s limit. */
    private const val MAX_SECONDS = 86_400L

    /** False when no app takes it, or it's too long for one. */
    fun start(context: Context, request: TimerRequest): Boolean {
        val seconds = request.durationMs / MS_PER_SECOND
        if (seconds !in 1..MAX_SECONDS) return false
        val intent = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, seconds.toInt())
            .putExtra(AlarmClock.EXTRA_MESSAGE, request.label)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    private const val MS_PER_SECOND = 1000L
}

// "Alarms & reminders": only reached where the access can be off (Android 12, the play flavor).
@SuppressLint("InlinedApi")
private fun openExactAlarmSettings(context: Context) {
    runCatching {
        context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:${context.packageName}".toUri()))
    }
}

/** Sound and vibration for one kind of notification live in Android (SET-9). */
fun openChannelSettings(context: Context, channel: Channel) {
    val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        .putExtra(Settings.EXTRA_CHANNEL_ID, channel.id)
    runCatching { context.startActivity(intent) }
}
