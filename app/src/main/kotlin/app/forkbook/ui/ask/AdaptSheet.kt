package app.forkbook.ui.ask

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.domain.UnitConversions
import app.forkbook.core.model.AdaptPreset
import app.forkbook.core.model.EnergyUnit
import app.forkbook.ui.ai.AiOptionalBody
import app.forkbook.ui.format.Formats
import app.forkbook.ui.help.HelpEntry
import app.forkbook.ui.help.HelpLink
import app.forkbook.ui.nutrition.LocalEnergyUnit

/** What the Adapt sheet can do; the route turns these into view model calls and navigation. */
data class AdaptActions(
    val onPick: (AdaptPreset) -> Unit = {},
    val onHave: (String) -> Unit = {},
    val onOwnWords: (String) -> Unit = {},
    val onKcal: (Double?) -> Unit = {},
    val onAdapt: () -> Unit = {},
    val onSetUpAi: () -> Unit = {},
    val onTurnOnAi: () -> Unit = {},
    val onDismiss: () -> Unit = {},
)

/**
 * "Adapt…" (DSC-5), in the style of Forkcast's budget sheet (`TodayBudgetSheet.kt`): the title and the recipe, the
 * goals as one list to pick from, what the picked one needs typed under it, and one full-width Adapt.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdaptSheet(state: AdaptUiState, actions: AdaptActions) {
    ModalBottomSheet(onDismissRequest = actions.onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        AdaptContent(state, actions)
    }
}

/** The order presets are offered in; a calorie target and the user's own words last, as they need typing. */
private val PRESETS = listOf(
    AdaptPreset.LIGHTER,
    AdaptPreset.HIGHER_PROTEIN,
    AdaptPreset.FEWER_CARBS,
    AdaptPreset.VEGETARIAN,
    AdaptPreset.USE_WHAT_I_HAVE,
    AdaptPreset.CALORIE_TARGET,
    AdaptPreset.OWN_WORDS,
)

@Composable
fun AdaptContent(state: AdaptUiState, actions: AdaptActions) {
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
    ) {
        if (!state.aiReady) {
            NotReady(!state.aiEnabled, actions)
            return@Column
        }
        Text(stringResource(R.string.adapt_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        Text(state.title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            stringResource(R.string.adapt_how),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp, bottom = 2.dp).semantics { heading() },
        )
        Column(Modifier.selectableGroup()) {
            PRESETS.forEach { preset ->
                PresetRow(preset, selected = state.preset == preset) { actions.onPick(preset) }
                if (state.preset == preset) Extra(preset, state, actions)
            }
        }
        Button(
            onClick = actions.onAdapt,
            enabled = state.canAdapt,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 56.dp),
        ) { Text(stringResource(R.string.adapt_action)) }
        Text(
            stringResource(R.string.adapt_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
        HelpLink(HelpEntry.AI_ADAPT)
    }
}

@Composable
private fun PresetRow(preset: AdaptPreset, selected: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(stringResource(presetLabel(preset)), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
    }
}

/** What the picked goal needs typed, right under it: what you have, a calorie target, or your own words. */
@Composable
private fun Extra(preset: AdaptPreset, state: AdaptUiState, actions: AdaptActions) {
    val field = Modifier.fillMaxWidth().padding(start = 48.dp, bottom = 8.dp)
    when (preset) {
        AdaptPreset.USE_WHAT_I_HAVE -> OutlinedTextField(
            value = state.have,
            onValueChange = actions.onHave,
            label = { Text(stringResource(R.string.adapt_have_field)) },
            placeholder = { Text(stringResource(R.string.adapt_have_hint)) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            minLines = 2,
            modifier = field,
        )
        AdaptPreset.OWN_WORDS -> OutlinedTextField(
            value = state.ownWords,
            onValueChange = actions.onOwnWords,
            label = { Text(stringResource(R.string.adapt_own_field)) },
            placeholder = { Text(stringResource(R.string.adapt_own_hint)) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            minLines = 2,
            modifier = field,
        )
        AdaptPreset.CALORIE_TARGET -> CalorieField(state, actions.onKcal, field)
        else -> Unit
    }
}

/** Typed in the unit the user reads; the target itself is always kcal (CLAUDE.md rule 13), as in the Library's filters. */
@Composable
private fun CalorieField(state: AdaptUiState, onKcal: (Double?) -> Unit, modifier: Modifier) {
    val locale = LocalConfiguration.current.locales[0]
    val kj = LocalEnergyUnit.current == EnergyUnit.KJ
    var text by rememberSaveable { mutableStateOf(state.kcal?.let { Formats.number(if (kj) UnitConversions.kcalToKj(it) else it, locale) }.orEmpty()) }
    val typed = Formats.parseNumber(text, locale)
    val kcal = typed?.let { if (kj) UnitConversions.kjToKcal(it) else it }
    val valid = kcal != null && kcal in AdaptUiState.MIN_KCAL..AdaptUiState.MAX_KCAL
    OutlinedTextField(
        value = text,
        onValueChange = {
            text = it
            onKcal(Formats.parseNumber(it, locale)?.let { n -> if (kj) UnitConversions.kjToKcal(n) else n })
        },
        label = { Text(stringResource(if (kj) R.string.adapt_kj_field else R.string.adapt_kcal_field)) },
        supportingText = if (text.isNotBlank() && !valid) {
            { Text(stringResource(R.string.adapt_kcal_error)) }
        } else {
            null
        },
        isError = text.isNotBlank() && !valid,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
        modifier = modifier,
    )
}

/** Forkcast's AiOptional, in the sheet, as on the Ideas sheet. "Not now" closes. */
@Composable
private fun NotReady(off: Boolean, actions: AdaptActions) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(horizontal = 8.dp)) {
        AiOptionalBody(off)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 16.dp)) {
        Button(onClick = if (off) actions.onTurnOnAi else actions.onSetUpAi, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text(stringResource(if (off) R.string.ai_off_turn_on else R.string.ai_optional_set_up))
        }
        OutlinedButton(onClick = actions.onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.ai_optional_not_now))
        }
    }
}

/** Each goal's name, on the sheet and as "You asked for" in review. */
fun presetLabel(preset: AdaptPreset): Int = when (preset) {
    AdaptPreset.LIGHTER -> R.string.adapt_lighter
    AdaptPreset.HIGHER_PROTEIN -> R.string.adapt_protein
    AdaptPreset.FEWER_CARBS -> R.string.adapt_carbs
    AdaptPreset.VEGETARIAN -> R.string.adapt_vegetarian
    AdaptPreset.USE_WHAT_I_HAVE -> R.string.adapt_have
    AdaptPreset.CALORIE_TARGET -> R.string.adapt_kcal
    AdaptPreset.OWN_WORDS -> R.string.adapt_own
}
