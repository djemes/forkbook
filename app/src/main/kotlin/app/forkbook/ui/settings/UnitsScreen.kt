package app.forkbook.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.R
import app.forkbook.core.model.UnitSystem

@Composable
fun UnitsRoute(onBack: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val country = LocalConfiguration.current.locales[0].country
    settings?.let { UnitsScreen(it.units ?: UnitSystem.forCountry(country), viewModel::setUnits, onBack) }
}

/** Settings › Units (SET-2). Phase 3 applies the choice in cooking mode; a recipe's own text never changes. */
@Composable
fun UnitsScreen(units: UnitSystem, onUnits: (UnitSystem) -> Unit, onBack: () -> Unit) {
    SettingsScaffold(title = stringResource(R.string.settings_units), onBack = onBack) {
        Text(
            stringResource(R.string.units_body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        UnitsChoice(units, onUnits)
    }
}

/** Metric or US, here and in first run. */
@Composable
fun UnitsChoice(units: UnitSystem, onUnits: (UnitSystem) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.selectableGroup()) {
        listOf(
            Triple(UnitSystem.METRIC, R.string.units_metric, R.string.units_metric_summary),
            Triple(UnitSystem.US, R.string.units_us, R.string.units_us_summary),
        ).forEach { (system, label, summary) ->
            val selected = units == system
            ListItem(
                headlineContent = { Text(stringResource(label)) },
                supportingContent = { Text(stringResource(summary)) },
                leadingContent = { RadioButton(selected = selected, onClick = null) },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
                modifier = Modifier.selectable(selected = selected, role = Role.RadioButton) { onUnits(system) },
            )
        }
    }
}
