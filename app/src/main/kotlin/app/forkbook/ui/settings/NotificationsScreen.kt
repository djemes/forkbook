package app.forkbook.ui.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.R
import app.forkbook.core.data.notify.Channel
import app.forkbook.ui.common.notificationsAllowed
import app.forkbook.ui.common.openNotificationSettings
import app.forkbook.ui.cooking.openChannelSettings

@Composable
fun NotificationsRoute(onBack: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val asked = settings?.notifications?.permissionAsked ?: return
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(notificationsAllowed(context)) }
    LifecycleResumeEffect(Unit) {
        allowed = notificationsAllowed(context)
        onPauseOrDispose { }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowed = notificationsAllowed(context)
        viewModel.notificationsAsked()
    }
    NotificationsScreen(
        allowed = allowed,
        onTurnOn = {
            // Android asks once; after that the answer can only change in its settings (Forkcast's pattern).
            if (!asked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) permission.launch(Manifest.permission.POST_NOTIFICATIONS) else openNotificationSettings(context)
        },
        onChannel = { openChannelSettings(context, it) },
        onBack = onBack,
    )
}

/** Settings › Notifications (SET-9): one Android channel per kind. Kinds join with their phases. */
@Composable
fun NotificationsScreen(allowed: Boolean, onTurnOn: () -> Unit, onChannel: (Channel) -> Unit, onBack: () -> Unit) {
    SettingsScaffold(title = stringResource(R.string.settings_notifications), onBack = onBack) {
        if (!allowed) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.nset_permission_off), color = MaterialTheme.colorScheme.error)
                OutlinedButton(onClick = onTurnOn, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.nset_turn_on)) }
            }
        }
        Text(
            stringResource(R.string.nset_body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        ChannelRow(Channel.TIMER_ALARMS, R.string.nset_timer_alarms_body, onChannel)
        ChannelRow(Channel.TIMER_COUNTDOWN, R.string.nset_timer_countdown_body, onChannel)
        ChannelRow(Channel.IMPORTS, R.string.nset_imports_body, onChannel)
    }
}

@Composable
private fun ChannelRow(channel: Channel, @StringRes summary: Int, onChannel: (Channel) -> Unit) {
    ListItem(
        headlineContent = { Text(stringResource(channel.title)) },
        supportingContent = { Text(stringResource(summary)) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
        modifier = Modifier.clickable { onChannel(channel) },
    )
}
