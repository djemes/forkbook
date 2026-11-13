package app.forkbook.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.R
import app.forkbook.core.data.settings.CookingSettings
import app.forkbook.core.data.settings.PantrySettings
import app.forkbook.ui.common.ToggleRow

@Composable
fun CookingSettingsRoute(onBack: () -> Unit, onPantry: () -> Unit = {}, viewModel: SettingsViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    settings?.let { s -> CookingSettingsScreen(s.cooking, { change -> viewModel.setCooking(change) }, onBack, s.pantry, onPantry) }
}

/** Settings › Cooking (SET-2), with Pantry staples (Phase 8.17). */
@Composable
fun CookingSettingsScreen(
    settings: CookingSettings,
    onChange: ((CookingSettings) -> CookingSettings) -> Unit,
    onBack: () -> Unit,
    pantry: PantrySettings = PantrySettings(),
    onPantry: () -> Unit = {},
) {
    SettingsScaffold(title = stringResource(R.string.settings_cooking), onBack = onBack) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            ToggleRow(stringResource(R.string.cooking_keep_screen_on), stringResource(R.string.cooking_keep_screen_on_body), settings.keepScreenOn) { on ->
                onChange { it.copy(keepScreenOn = on) }
            }
            ToggleRow(stringResource(R.string.cooking_use_clock), stringResource(R.string.cooking_use_clock_body), settings.useClockApp) { on ->
                onChange { it.copy(useClockApp = on) }
            }
            ToggleRow(stringResource(R.string.cooking_unpin_after), stringResource(R.string.cooking_unpin_after_body), settings.unpinAfterCooking) { on ->
                onChange { it.copy(unpinAfterCooking = on) }
            }
        }
        Text(
            stringResource(R.string.cooking_timer_options_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp),
        )
        ListItem(
            headlineContent = { Text(stringResource(R.string.settings_pantry)) },
            supportingContent = { Text(stringResource(pantrySummary(pantry))) },
            trailingContent = { Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null) },
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
            modifier = Modifier.clickable(onClick = onPantry),
        )
    }
}
