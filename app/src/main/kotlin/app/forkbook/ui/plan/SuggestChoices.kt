package app.forkbook.ui.plan

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.data.settings.PlanningSettings
import app.forkbook.core.model.DietFocus
import app.forkbook.core.model.DietRule
import app.forkbook.core.model.Equipment
import app.forkbook.ui.format.Formats

private enum class Choice { DIET, FOCUS, WEEKDAYS, WEEKEND, KITCHEN }

/** What Swap and Fill my week go by (PLAN-15, PLAN-18), in Settings › Meal planning. */
@Composable
internal fun SuggestChoices(choices: PlanningSettings, actions: PlanningActions) {
    var open by rememberSaveable { mutableStateOf<Choice?>(null) }
    Muted(stringResource(R.string.planning_suggest_hint), Modifier.padding(horizontal = 16.dp))
    ChoiceRow(stringResource(R.string.taste_title), stringResource(R.string.taste_summary), actions.onTaste)
    ChoiceRow(stringResource(R.string.diet_title), stringResource(choices.dietRule?.let(::dietName) ?: R.string.planning_not_set)) { open = Choice.DIET }
    ChoiceRow(stringResource(R.string.focus_title), stringResource(choices.dietFocus?.let(::focusName) ?: R.string.planning_not_set)) { open = Choice.FOCUS }
    ChoiceRow(stringResource(R.string.time_weekdays), timeText(choices.weekdayMinutes)) { open = Choice.WEEKDAYS }
    ChoiceRow(stringResource(R.string.time_weekend), timeText(choices.weekendMinutes)) { open = Choice.WEEKEND }
    ChoiceRow(stringResource(R.string.kitchen_title), kitchenText(choices.missingEquipment)) { open = Choice.KITCHEN }
    open?.let { ChoiceDialog(it, choices, onDismiss = { open = null }, onChoices = actions.onChoices) }
}

@Composable
private fun ChoiceDialog(choice: Choice, choices: PlanningSettings, onDismiss: () -> Unit, onChoices: ((PlanningSettings) -> PlanningSettings) -> Unit) {
    val none = stringResource(R.string.planning_not_set)
    val set = { change: (PlanningSettings) -> PlanningSettings ->
        onDismiss()
        onChoices(change)
    }
    when (choice) {
        Choice.DIET -> PickOneDialog(
            R.string.diet_title, R.string.diet_body, listOf(null) + DietRule.entries, choices.dietRule, onDismiss,
            name = { rule -> rule?.let { stringResource(dietName(it)) } ?: none },
        ) { rule -> set { it.copy(dietRule = rule) } }
        Choice.FOCUS -> PickOneDialog(
            R.string.focus_title, R.string.focus_body, listOf(null) + DietFocus.entries, choices.dietFocus, onDismiss,
            name = { focus -> focus?.let { stringResource(focusName(it)) } ?: none },
        ) { focus -> set { it.copy(dietFocus = focus) } }
        Choice.WEEKDAYS -> TimeDialog(R.string.time_weekdays, choices.weekdayMinutes, onDismiss) { minutes -> set { it.copy(weekdayMinutes = minutes) } }
        Choice.WEEKEND -> TimeDialog(R.string.time_weekend, choices.weekendMinutes, onDismiss) { minutes -> set { it.copy(weekendMinutes = minutes) } }
        Choice.KITCHEN -> KitchenDialog(choices.missingEquipment, onDismiss) { missing -> set { it.copy(missingEquipment = missing) } }
    }
}

@Composable
private fun TimeDialog(@StringRes title: Int, minutes: Int?, onDismiss: () -> Unit, onPick: (Int?) -> Unit) =
    PickOneDialog(title, R.string.time_body, TIMES, minutes, onDismiss, name = { timeText(it) }, onPick = onPick)

/** One of a few, saved with the tap, as Forkcast's choice dialogs. */
@Composable
private fun <T> PickOneDialog(
    @StringRes title: Int,
    @StringRes body: Int,
    options: List<T>,
    selected: T,
    onDismiss: () -> Unit,
    name: @Composable (T) -> String,
    onPick: (T) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Muted(stringResource(body), Modifier.padding(bottom = 8.dp))
                Column(Modifier.selectableGroup()) {
                    options.forEach { option ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .selectable(selected = option == selected, role = Role.RadioButton) { onPick(option) },
                        ) {
                            RadioButton(selected = option == selected, onClick = null)
                            Text(name(option), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 16.dp))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** What the kitchen has: everything until it's unticked. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KitchenDialog(missing: Set<Equipment>, onDismiss: () -> Unit, onSave: (Set<Equipment>) -> Unit) {
    var without by rememberSaveable { mutableStateOf(ArrayList(missing)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.kitchen_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Muted(stringResource(R.string.kitchen_body))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    Equipment.entries.forEach { item ->
                        FilterChip(
                            selected = item !in without,
                            onClick = { without = ArrayList(if (item in without) without - item else without + item) },
                            label = { Text(stringResource(equipmentName(item))) },
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(without.toSet()) }) { Text(stringResource(R.string.targets_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun kitchenText(missing: Set<Equipment>): String {
    if (missing.isEmpty()) return stringResource(R.string.kitchen_all)
    val locale = LocalConfiguration.current.locales[0]
    return stringResource(R.string.kitchen_without, listText(Equipment.entries.filter { it in missing }.map { stringResource(equipmentName(it)).lowercase(locale) }))
}

@Composable
private fun timeText(minutes: Int?): String =
    if (minutes == null) stringResource(R.string.time_any) else stringResource(R.string.time_up_to, Formats.duration(minutes, LocalConfiguration.current.locales[0]))

@StringRes
private fun focusName(focus: DietFocus): Int = when (focus) {
    DietFocus.HIGH_PROTEIN -> R.string.focus_protein
    DietFocus.MEDITERRANEAN -> R.string.focus_mediterranean
    DietFocus.LOWER_CARB -> R.string.focus_carb
    DietFocus.HIGH_FIBER -> R.string.focus_fiber
}

@StringRes
private fun equipmentName(item: Equipment): Int = when (item) {
    Equipment.OVEN -> R.string.kitchen_oven
    Equipment.AIR_FRYER -> R.string.kitchen_air_fryer
    Equipment.SLOW_COOKER -> R.string.kitchen_slow_cooker
    Equipment.PRESSURE_COOKER -> R.string.kitchen_pressure_cooker
    Equipment.MICROWAVE -> R.string.kitchen_microwave
    Equipment.GRILL -> R.string.kitchen_grill
    Equipment.BLENDER -> R.string.kitchen_blender
}

/** Minutes offered; null is any time. */
private val TIMES = listOf(null, 20, 30, 45, 60, 90)
