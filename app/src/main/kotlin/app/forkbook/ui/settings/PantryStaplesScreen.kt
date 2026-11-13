package app.forkbook.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.R
import app.forkbook.core.data.settings.PantrySettings
import app.forkbook.core.model.PantryMode

@Composable
fun PantryStaplesRoute(onBack: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    settings?.let { s -> PantryStaplesScreen(s.pantry, viewModel::setPantry, onBack) }
}

/**
 * Settings › Cooking › Pantry staples (Phase 8.17): off by default. Hide leaves them unticked when adding a recipe;
 * Probably have adds them in a folded section at the end of the list. Until the list is changed it shows the app's
 * suggestions in its language, and any change saves the list as shown.
 */
@Composable
fun PantryStaplesScreen(pantry: PantrySettings, onChange: (PantrySettings) -> Unit, onBack: () -> Unit) {
    val names = pantry.names ?: stringArrayResource(R.array.pantry_suggested).toList()
    var adding by rememberSaveable { mutableStateOf("") }
    fun add() {
        val name = adding.trim()
        if (name.isNotEmpty() && names.none { it.equals(name, ignoreCase = true) }) onChange(pantry.copy(names = names + name))
        adding = ""
    }
    SettingsScaffold(title = stringResource(R.string.settings_pantry), onBack = onBack) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.pantry_body), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Column(Modifier.selectableGroup()) {
                ModeRow(PantryMode.OFF, R.string.pantry_mode_off, R.string.pantry_mode_off_body, pantry.mode) { onChange(pantry.copy(mode = it, names = names)) }
                ModeRow(PantryMode.HIDE, R.string.pantry_mode_hide, R.string.pantry_mode_hide_body, pantry.mode) { onChange(pantry.copy(mode = it, names = names)) }
                ModeRow(PantryMode.COLLAPSE, R.string.pantry_mode_collapse, R.string.pantry_mode_collapse_body, pantry.mode) {
                    onChange(pantry.copy(mode = it, names = names))
                }
            }
            Text(
                stringResource(R.string.pantry_list_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 16.dp).semantics { heading() },
            )
            Text(stringResource(R.string.pantry_list_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (names.isEmpty()) Text(stringResource(R.string.pantry_empty), style = MaterialTheme.typography.bodyLarge)
            names.forEach { name ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    IconButton(onClick = { onChange(pantry.copy(names = names - name)) }) {
                        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.pantry_remove, name))
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = adding,
                    onValueChange = { adding = it.take(MAX_NAME) },
                    label = { Text(stringResource(R.string.pantry_add_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { add() }),
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { add() }, enabled = adding.isNotBlank()) { Text(stringResource(R.string.pantry_add)) }
            }
        }
    }
}

@Composable
private fun ModeRow(mode: PantryMode, @StringRes title: Int, @StringRes body: Int, current: PantryMode, onSelect: (PantryMode) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .selectable(selected = mode == current, role = Role.RadioButton) { onSelect(mode) }
            .padding(vertical = 8.dp),
    ) {
        RadioButton(selected = mode == current, onClick = null)
        Column(Modifier.padding(start = 16.dp).weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The Cooking page's row for this page, with what's on. */
@StringRes
fun pantrySummary(pantry: PantrySettings): Int = when (pantry.mode) {
    PantryMode.OFF -> R.string.pantry_summary_off
    PantryMode.HIDE -> R.string.pantry_summary_hide
    PantryMode.COLLAPSE -> R.string.pantry_summary_collapse
}

private const val MAX_NAME = 60
