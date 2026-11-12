package app.forkbook.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.model.Aisle
import app.forkbook.core.model.MeasureUnit
import app.forkbook.ui.format.measureName
import app.forkbook.ui.shopping.aisleName

/** What the Details sheet does to its line: the words as written, the parts, and putting the parts back. */
data class PartsActions(
    val onLine: (String) -> Unit = {},
    val onChange: (PartsForm) -> Unit = {},
    val onUndo: () -> Unit = {},
    val onDone: () -> Unit = {},
)

/**
 * An ingredient line's Details (Phase 8.17b): the line as written, which stays editable, and its parts as fields.
 * Every change goes to the form at once, as typing in the line does; Done or a swipe closes it. Nothing is saved
 * until the editor's Save.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PartsSheet(line: String, form: PartsForm, byHand: Boolean, actions: PartsActions) {
    ModalBottomSheet(onDismissRequest = actions.onDone, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        PartsContent(line, form, byHand, actions, Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().imePadding())
    }
}

@Composable
fun PartsContent(line: String, form: PartsForm, byHand: Boolean, actions: PartsActions, modifier: Modifier = Modifier) {
    val errors = form.errors()
    val change = actions.onChange
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
        Text(stringResource(R.string.parts_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        Text(stringResource(R.string.parts_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(
            value = line,
            onValueChange = actions.onLine,
            label = { Text(stringResource(R.string.parts_line)) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        // A Row, not a FlowRow, as the editor's times: text fields only shrink below 280 dp with a weight.
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NumberPart(form.amount, { change(form.copy(amount = it)) }, R.string.parts_amount, PartsError.AMOUNT in errors, R.string.parts_error_number, Modifier.weight(1f))
            NumberPart(
                form.amountMax,
                { change(form.copy(amountMax = it)) },
                R.string.parts_amount_max,
                PartsError.AMOUNT_MAX in errors,
                R.string.parts_error_range,
                Modifier.weight(1f),
                hint = R.string.parts_amount_max_hint,
            )
        }
        UnitPicker(form.unit, R.string.parts_unit) { change(form.copy(unit = it)) }
        TextPart(form.name, { change(form.copy(name = it)) }, R.string.parts_name, hint = R.string.parts_name_hint, capitalize = false)
        TextPart(form.preparation, { change(form.copy(preparation = it)) }, R.string.parts_preparation, placeholder = R.string.parts_preparation_hint)
        TextPart(form.note, { change(form.copy(note = it)) }, R.string.parts_note, placeholder = R.string.parts_note_hint)
        TextPart(form.alternatives, { change(form.copy(alternatives = it)) }, R.string.parts_alternatives, hint = R.string.parts_alternatives_hint)
        AislePicker(form.aisle) { change(form.copy(aisle = it)) }
        Column {
            Flag(R.string.parts_optional, null, form.optional) { change(form.copy(optional = it)) }
            Flag(R.string.parts_to_taste, R.string.parts_to_taste_hint, form.toTaste) { change(form.copy(toTaste = it)) }
        }

        Text(
            stringResource(R.string.parts_buy_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 8.dp).semantics { heading() },
        )
        Text(stringResource(R.string.parts_buy_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextPart(form.buyName, { change(form.copy(buyName = it)) }, R.string.parts_buy_name, capitalize = false)
        NumberPart(
            form.buyAmount,
            { change(form.copy(buyAmount = it, buyEstimate = false)) },
            R.string.parts_buy_amount,
            PartsError.BUY_AMOUNT in errors,
            R.string.parts_error_number,
            Modifier.fillMaxWidth(),
            hint = R.string.parts_buy_estimate.takeIf { form.buyEstimate && form.buyAmount.isNotBlank() },
        )
        UnitPicker(form.buyUnit, R.string.parts_unit) { change(form.copy(buyUnit = it, buyEstimate = false)) }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        ) {
            if (byHand) {
                TextButton(onClick = actions.onUndo, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.parts_undo)) }
            }
            Button(onClick = actions.onDone, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.parts_done)) }
        }
    }
}

@Composable
private fun NumberPart(value: String, onChange: (String) -> Unit, label: Int, isError: Boolean, error: Int, modifier: Modifier, hint: Int? = null) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(label), maxLines = 1) },
        isError = isError,
        supportingText = when {
            isError -> ({ Text(stringResource(error)) })
            hint != null -> ({ Text(stringResource(hint)) })
            else -> null
        },
        singleLine = true,
        // Text, not a number pad: "1/2" and "1½" are amounts too.
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Next),
        modifier = modifier,
    )
}

@Composable
private fun TextPart(value: String, onChange: (String) -> Unit, label: Int, hint: Int? = null, placeholder: Int? = null, capitalize: Boolean = true) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(label)) },
        placeholder = placeholder?.let { { Text(stringResource(it)) } },
        supportingText = hint?.let { { Text(stringResource(it)) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            capitalization = if (capitalize) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
            imeAction = ImeAction.Next,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun Flag(label: Int, hint: Int?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange),
    ) {
        Checkbox(checked = checked, onCheckedChange = null, modifier = Modifier.padding(end = 12.dp))
        Column {
            Text(stringResource(label), style = MaterialTheme.typography.bodyLarge)
            hint?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

/** The format's units (every `MeasureUnit`), with "No unit" first for a count. */
@Composable
private fun UnitPicker(unit: MeasureUnit?, label: Int, onPick: (MeasureUnit?) -> Unit) {
    Picker(stringResource(measureName(unit)), label, listOf(null) + MeasureUnit.entries, { stringResource(measureName(it)) }, onPick)
}

@Composable
private fun AislePicker(aisle: Aisle?, onPick: (Aisle?) -> Unit) {
    val name: @Composable (Aisle?) -> String = { a -> stringResource(a?.let { aisleName(it) } ?: R.string.parts_aisle_auto) }
    Picker(name(aisle), R.string.parts_aisle, listOf(null) + Aisle.entries, name, onPick)
}

/** A read-only field that opens a menu, as Settings › AI services' provider picker. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> Picker(value: String, label: Int, options: List<T>, name: @Composable (T) -> String, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(stringResource(label)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = open) },
            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(name(option)) },
                    onClick = {
                        open = false
                        onPick(option)
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
        }
    }
}
