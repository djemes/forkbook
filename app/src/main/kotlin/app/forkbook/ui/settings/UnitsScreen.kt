package app.forkbook.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.R
import app.forkbook.core.model.EnergyUnit
import app.forkbook.core.model.UnitSystem

@Composable
fun UnitsRoute(onBack: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val country = LocalConfiguration.current.locales[0].country
    settings?.let { UnitsScreen(it.units ?: UnitSystem.forCountry(country), it.energy, viewModel::setUnits, viewModel::setEnergy, onBack) }
}

/** Settings › Units (SET-2): the default in cooking mode, and how energy reads. A recipe's own text never changes. */
@Composable
fun UnitsScreen(units: UnitSystem, energy: EnergyUnit, onUnits: (UnitSystem) -> Unit, onEnergy: (EnergyUnit) -> Unit, onBack: () -> Unit) {
    SettingsScaffold(title = stringResource(R.string.settings_units), onBack = onBack) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.units_body), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            UnitsChoice(units, energy, onUnits, onEnergy)
        }
    }
}

/** Forkcast's rows, here and in first run: amounts, then energy. */
@Composable
fun UnitsChoice(units: UnitSystem, energy: EnergyUnit, onUnits: (UnitSystem) -> Unit, onEnergy: (EnergyUnit) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SegmentRow(
            label = stringResource(R.string.units_amounts),
            options = listOf(UnitSystem.METRIC to R.string.units_metric, UnitSystem.US to R.string.units_us),
            selected = units,
            onSelect = onUnits,
        )
        SegmentRow(
            label = stringResource(R.string.units_energy),
            options = listOf(EnergyUnit.KCAL to R.string.units_kcal, EnergyUnit.KJ to R.string.units_kj),
            selected = energy,
            onSelect = onEnergy,
        )
    }
}

@Composable
private fun <T> SegmentRow(label: String, options: List<Pair<T, Int>>, selected: T, onSelect: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.titleSmall)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { i, (value, text) ->
                SegmentedButton(
                    selected = value == selected,
                    onClick = { onSelect(value) },
                    shape = SegmentedButtonDefaults.itemShape(i, options.size),
                ) { Text(stringResource(text)) }
            }
        }
    }
}
