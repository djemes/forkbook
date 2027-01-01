package app.forkbook.ui.settings

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.forkbook.R
import app.forkbook.core.data.notify.Channel
import app.forkbook.core.data.settings.NotificationSettings
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.data.timer.TimerEngine
import app.forkbook.ui.common.TimeChip
import app.forkbook.ui.common.TimeDialog
import app.forkbook.ui.common.notificationsAllowed
import app.forkbook.ui.common.openNotificationSettings
import app.forkbook.ui.cooking.openChannelSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class NotificationsViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val timers: TimerEngine,
) : ViewModel() {
    val state: StateFlow<NotificationSettings?> = settings.settings.map { it.notifications }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    /** "Remind me to back up": the Library's card, so it lives with the backup settings, as in Forkcast. */
    val backupReminder: StateFlow<Boolean> = settings.settings.map { it.backup.reminder }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), true)

    fun setBackupReminder(on: Boolean) = viewModelScope.launch { settings.update { it.copy(backup = it.backup.copy(reminder = on)) } }

    fun update(change: (NotificationSettings) -> NotificationSettings) = viewModelScope.launch {
        settings.update { it.copy(notifications = change(it.notifications)) }
    }

    /** A running timer's countdown follows the switch at once. */
    fun setTimerCountdown(on: Boolean) = viewModelScope.launch {
        settings.update { it.copy(notifications = it.notifications.copy(timerCountdownEnabled = on)) }
        timers.recover(restarted = false)
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

@Composable
fun NotificationsRoute(onBack: () -> Unit, viewModel: NotificationsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val backupReminder by viewModel.backupReminder.collectAsStateWithLifecycle()
    val s = state ?: return
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(notificationsAllowed(context)) }
    // Back from Android's settings, the line goes as soon as they're on. Forkcast's stays until the page reopens.
    LifecycleResumeEffect(Unit) {
        allowed = notificationsAllowed(context)
        onPauseOrDispose { }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowed = notificationsAllowed(context)
        viewModel.update { it.copy(permissionAsked = true) }
    }

    /** Turning a notification on asks for the permission in context, once. */
    fun enabled() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !s.permissionAsked &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    NotificationsScreen(
        settings = s,
        allowed = allowed,
        onOpenSystem = { openNotificationSettings(context) },
        onChannel = { openChannelSettings(context, it) },
        onTimerCountdown = { on ->
            viewModel.setTimerCountdown(on)
            if (on) enabled()
        },
        onImports = { on ->
            viewModel.update { it.copy(importsEnabled = on) }
            if (on) enabled()
        },
        onBackupFailed = { on ->
            viewModel.update { it.copy(backupFailedEnabled = on) }
            if (on) enabled()
        },
        backupReminder = backupReminder,
        onBackupReminder = { viewModel.setBackupReminder(it) },
        plan = PlanReminderActions(
            onPrep = { on ->
                viewModel.update { it.copy(prepEnabled = on) }
                if (on) enabled()
            },
            onPrepTime = { minute -> viewModel.update { it.copy(prepMinute = minute) } },
            onFreezer = { on ->
                viewModel.update { it.copy(freezerEnabled = on) }
                if (on) enabled()
            },
            onFreezerTime = { minute -> viewModel.update { it.copy(freezerMinute = minute) } },
        ),
        onBack = onBack,
    )
}

/** The meal plan's reminders and their times (PLAN-14). */
data class PlanReminderActions(
    val onPrep: (Boolean) -> Unit = {},
    val onPrepTime: (Int) -> Unit = {},
    val onFreezer: (Boolean) -> Unit = {},
    val onFreezerTime: (Int) -> Unit = {},
)

/** Settings › Notifications (SET-9), Forkcast's page. Timer alarms has no switch (planning/DESIGN.md §1), and kinds join with their phases. */
@Composable
fun NotificationsScreen(
    settings: NotificationSettings,
    allowed: Boolean,
    onOpenSystem: () -> Unit,
    onChannel: (Channel) -> Unit,
    onTimerCountdown: (Boolean) -> Unit,
    onImports: (Boolean) -> Unit,
    onBack: () -> Unit,
    onBackupFailed: (Boolean) -> Unit = {},
    backupReminder: Boolean = true,
    onBackupReminder: (Boolean) -> Unit = {},
    plan: PlanReminderActions = PlanReminderActions(),
) {
    SettingsScaffold(title = stringResource(R.string.settings_notifications), onBack = onBack) {
        if (!allowed && settings.permissionAsked) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.nset_permission_off), color = MaterialTheme.colorScheme.error)
                OutlinedButton(onClick = onOpenSystem, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.nset_open_system)) }
            }
        }
        ListItem(
            headlineContent = { Text(stringResource(Channel.TIMER_ALARMS.title)) },
            supportingContent = { Text(stringResource(R.string.nset_timer_alarms_body)) },
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
            modifier = Modifier.clickable { onChannel(Channel.TIMER_ALARMS) },
        )
        NotificationRow(Channel.TIMER_COUNTDOWN, R.string.nset_timer_countdown_body, settings.timerCountdownEnabled, onTimerCountdown)
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        ReminderRow(R.string.nset_prep, R.string.nset_prep_body, settings.prepEnabled, settings.prepMinute, plan.onPrepTime, plan.onPrep)
        ReminderRow(R.string.nset_freezer, R.string.nset_freezer_body, settings.freezerEnabled, settings.freezerMinute, plan.onFreezerTime, plan.onFreezer)
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        NotificationRow(Channel.IMPORTS, R.string.nset_imports_body, settings.importsEnabled, onImports)
        NotificationRow(Channel.BACKUP_FAILED, R.string.nset_backup_failed_body, settings.backupFailedEnabled, onBackupFailed)
        // A card on the Library, not a notification: no permission needed.
        SwitchRow(stringResource(R.string.backup_reminder), stringResource(R.string.backup_reminder_detail), backupReminder, onBackupReminder)
    }
}

/** A notification with its switch: title, one line, and the whole row toggles. */
@Composable
private fun NotificationRow(channel: Channel, @StringRes body: Int, checked: Boolean, onChange: (Boolean) -> Unit) =
    SwitchRow(stringResource(channel.title), stringResource(body), checked, onChange)

/** A reminder with its switch and, while it's on, its time. */
@Composable
private fun ReminderRow(@StringRes title: Int, @StringRes body: Int, checked: Boolean, minute: Int, onTime: (Int) -> Unit, onChange: (Boolean) -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    val name = stringResource(title)
    SwitchRow(name, stringResource(body), checked, onChange) { TimeChip(name, minute) { editing = true } }
    if (editing) TimeDialog(name, minute, onDismiss = { editing = false }, onPick = onTime)
}

/** Forkcast's `ToggleRow`: at a large font, [time] moves under the description, still inside the row. */
@Composable
private fun SwitchRow(title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit, time: (@Composable () -> Unit)? = null) {
    val roomy = LocalDensity.current.fontScale <= ROOMY_FONT
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (checked && !roomy) time?.invoke()
        }
        if (checked && roomy) time?.invoke()
        Switch(checked = checked, onCheckedChange = null, modifier = Modifier.padding(start = 12.dp))
    }
}

private const val ROOMY_FONT = 1.3f
