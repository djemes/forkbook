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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.domain.ingredient.IngredientSplitter
import app.forkbook.core.domain.ingredient.PastedIngredients
import app.forkbook.ui.cooking.withUnit
import app.forkbook.ui.format.Formats

/** One pasted line on the check step: its words (editable), what it is, and whether it goes in. */
data class PasteRow(val text: String, val heading: Boolean = false, val ambiguous: Boolean = false, val ticked: Boolean = true) {
    fun toLine() = PastedIngredients.Line(text.trim(), heading, ambiguous)
}

/** The sheet's two steps: the pasted text, then its lines to check ([rows] not null). */
data class PasteState(val text: String = "", val rows: List<PasteRow>? = null) {
    val toAdd: List<PasteRow> get() = rows.orEmpty().filter { it.ticked && it.text.isNotBlank() }
    val count: Int get() = toAdd.count { !it.heading }
}

/**
 * "Paste ingredients" (Phase 8.17b): paste the list, then each line as the rules read it, to tick and fix before it
 * goes into the editor. Lines the rules aren't sure of say so in words and stand out as errors do.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PasteSheet(onAdd: (List<PastedIngredients.Line>) -> Unit, onDismiss: () -> Unit) {
    var state by rememberSaveable(stateSaver = PASTE_SAVER) { mutableStateOf(PasteState()) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        PasteContent(
            state,
            onChange = { state = it },
            onAdd = { onAdd(state.toAdd.map(PasteRow::toLine)) },
            modifier = Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().imePadding(),
        )
    }
}

@Composable
fun PasteContent(state: PasteState, onChange: (PasteState) -> Unit, onAdd: () -> Unit, modifier: Modifier = Modifier) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
        Text(stringResource(R.string.paste_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        val rows = state.rows
        if (rows == null) {
            OutlinedTextField(
                value = state.text,
                onValueChange = { onChange(state.copy(text = it)) },
                label = { Text(stringResource(R.string.paste_field)) },
                minLines = PASTE_LINES,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = { onChange(state.copy(rows = PastedIngredients.read(state.text).map { PasteRow(it.text, it.heading, it.ambiguous) })) },
                enabled = state.text.isNotBlank(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) { Text(stringResource(R.string.paste_read)) }
            return@Column
        }
        Text(stringResource(R.string.paste_check), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        rows.forEachIndexed { index, row ->
            PasteLine(row) { changed -> onChange(state.copy(rows = rows.toMutableList().also { it[index] = changed })) }
        }
        if (state.count == 0) {
            Text(stringResource(R.string.paste_none), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = { onChange(state.copy(rows = null)) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.paste_edit_text)) }
            Button(onClick = onAdd, enabled = state.count > 0, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) {
                Text(pluralStringResource(R.plurals.paste_add, state.count, state.count))
            }
        }
    }
}

@Composable
private fun PasteLine(row: PasteRow, onChange: (PasteRow) -> Unit) {
    Row(verticalAlignment = Alignment.Top) {
        // The box and the field are two targets: ticking never opens the keyboard.
        // Named by its line for TalkBack, since the line's field is a separate target.
        Checkbox(
            checked = row.ticked,
            onCheckedChange = { onChange(row.copy(ticked = it)) },
            modifier = Modifier.padding(top = 8.dp).semantics { contentDescription = row.text },
        )
        OutlinedTextField(
            value = row.text,
            onValueChange = { text ->
                val read = if (row.heading) row.copy(text = text) else PastedIngredients.reread(text).let { row.copy(text = text, ambiguous = it.ambiguous) }
                onChange(read)
            },
            label = if (row.heading) ({ Text(stringResource(R.string.paste_heading)) }) else null,
            isError = row.ambiguous && row.ticked,
            supportingText = when {
                row.heading -> null
                row.ambiguous -> ({ Text(stringResource(R.string.paste_check_line)) })
                else -> ({ Text(summary(row.text)) })
            },
            textStyle = if (row.heading) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyLarge,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.weight(1f),
        )
    }
}

/** How the rules read a line, in its parts: "3–4 cloves · garlic · smashed then peeled". */
@Composable
private fun summary(text: String): String {
    val locale = LocalConfiguration.current.locales[0]
    val split = remember(text) { IngredientSplitter.split(text) }
    val amount = split.quantity?.let { low ->
        val high = split.quantityMax?.let { Formats.number(it, locale) }
        val number = high?.let { stringResource(R.string.cooking_amount_range, Formats.number(low, locale), it) } ?: Formats.number(low, locale)
        withUnit(number, split.quantityMax ?: low, split.unit, unitWord = null)
    }
    val flags = listOfNotNull(
        stringResource(R.string.ingredient_optional).takeIf { split.isOptional },
        stringResource(R.string.ingredient_to_taste).takeIf { split.toTaste },
    )
    val alternatives = split.alternatives.map { stringResource(R.string.ingredient_or, it) }
    return (listOfNotNull(amount, split.canonicalName.ifBlank { null }, split.preparation, split.note) + alternatives + flags)
        .joinToString(stringResource(R.string.list_separator))
}

private const val PASTE_LINES = 6
private const val FIELDS = 4

private val PASTE_SAVER = listSaver<PasteState, Any>(
    save = { s -> listOf(s.text, s.rows != null) + s.rows.orEmpty().flatMap { listOf(it.text, it.heading, it.ambiguous, it.ticked) } },
    restore = { saved ->
        val rows = saved.drop(2).chunked(FIELDS).map { PasteRow(it[0] as String, it[1] as Boolean, it[2] as Boolean, it[3] as Boolean) }
        PasteState(saved[0] as String, rows.takeIf { saved[1] as Boolean })
    },
)
