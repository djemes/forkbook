package app.forkbook.ui.onboarding

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.forkbook.R
import app.forkbook.ui.common.notificationsAllowed

/**
 * The optional extras at the end of first run, in Forkcast's order: each card says what it gives, what it needs, and
 * where it lives in Settings. AI opens the setup guide; notifications ask Android's permission here, after the card's
 * sentence, and only from Android 13, where there is a permission to ask. Automatic backup opens Backup & data.
 */
@Composable
fun OnboardingExtras(aiReady: Boolean, backupReady: Boolean, onSetUpAi: () -> Unit, onBackup: () -> Unit, onNotificationsAsked: () -> Unit) {
    val context = LocalContext.current
    var notifications by remember { mutableStateOf(notificationsAllowed(context)) }
    LifecycleResumeEffect(Unit) {
        notifications = notificationsAllowed(context)
        onPauseOrDispose { }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notifications = notificationsAllowed(context)
        onNotificationsAsked()
    }

    Text(stringResource(R.string.onb_extras_title), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
    Text(stringResource(R.string.onb_extras_body), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    ExtraCard(
        icon = R.drawable.ic_auto_awesome,
        title = R.string.onb_extra_ai_title,
        body = R.string.onb_extra_ai_body,
        needs = R.string.onb_extra_ai_needs,
        settingsName = R.string.settings_ai,
        action = R.string.onb_extra_set_up,
        ready = aiReady,
        onAction = onSetUpAi,
    )
    ExtraCard(
        icon = R.drawable.ic_history,
        title = R.string.onb_extra_backup_title,
        body = R.string.onb_extra_backup_body,
        needs = R.string.onb_extra_backup_needs,
        settingsName = R.string.settings_backup_data,
        action = R.string.onb_extra_choose_folder,
        ready = backupReady,
        onAction = onBackup,
    )
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    ExtraCard(
        icon = R.drawable.ic_notifications,
        title = R.string.onb_extra_notify_title,
        body = R.string.onb_extra_notify_body,
        needs = R.string.onb_extra_notify_needs,
        settingsName = R.string.settings_notifications,
        action = R.string.onb_extra_turn_on,
        ready = notifications,
        onAction = { permission.launch(Manifest.permission.POST_NOTIFICATIONS) },
    )
}

@Composable
private fun ExtraCard(
    @DrawableRes icon: Int,
    @StringRes title: Int,
    @StringRes body: Int,
    @StringRes needs: Int,
    @StringRes settingsName: Int,
    @StringRes action: Int,
    ready: Boolean,
    onAction: () -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(20.dp))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        }
        Text(stringResource(body), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(needs), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            stringResource(R.string.onb_extra_later, stringResource(settingsName)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (ready) {
            // Icon and word together: color is never the only signal.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(painterResource(R.drawable.ic_check_circle), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Text(stringResource(R.string.onb_extra_ready), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
        } else {
            OutlinedButton(onClick = onAction, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(action)) }
        }
    }
}
