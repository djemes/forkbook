package app.forkbook.ui.common

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.ui.format.clockFormatter
import app.forkbook.ui.format.formatMinute

/** "3:00 AM" (or "03:00") for minutes after midnight, in the phone's style. */
@Composable
fun timeText(minute: Int): String = clockFormatter().formatMinute(minute)

/**
 * Forkcast's `MealTimeField`, used here for automatic backup's time: [label] over a button showing the time; tapping it
 * opens the clock.
 */
@Composable
fun TimeField(minute: Int, onChange: (Int) -> Unit, label: String, modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.titleSmall)
        OutlinedButton(onClick = { open = true }, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(painterResource(R.drawable.ic_schedule), contentDescription = null)
            Text(timeText(minute), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 8.dp))
        }
    }
    if (open) TimeDialog(label, minute, onDismiss = { open = false }, onChange)
}

/** The reminder's or backup's time on a clock. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeDialog(title: String, minute: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val is24 = DateFormat.is24HourFormat(LocalContext.current)
    val state = rememberTimePickerState(initialHour = minute / MINUTES_PER_HOUR, initialMinute = minute % MINUTES_PER_HOUR, is24Hour = is24)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) { TimePicker(state = state) }
        },
        confirmButton = {
            TextButton(onClick = {
                onPick(state.hour * MINUTES_PER_HOUR + state.minute)
                onDismiss()
            }) { Text(stringResource(R.string.backup_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Forkcast's `TimeChip`: a reminder's time beside its switch; tapping it opens the clock. */
@Composable
fun TimeChip(what: String, minute: Int, onClick: () -> Unit) {
    val description = stringResource(R.string.nset_change_time, what)
    AssistChip(
        onClick = onClick,
        label = { Text(timeText(minute)) },
        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = description },
    )
}

private const val MINUTES_PER_HOUR = 60
