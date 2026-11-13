package app.forkbook.ui.shopping

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.model.Aisle
import app.forkbook.core.model.ShoppingView

// The shopping list's controls: how it's organized, Move to aisle, and the one-line item dialog.

/** The Library's sort chip: how the list is organized (By aisle or A to Z), with a check on the one in use. */
@Composable
internal fun ViewChip(view: ShoppingView, onView: (ShoppingView) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        FilterChip(
            selected = false,
            onClick = { open = true },
            label = { Text(stringResource(viewName(view))) },
            leadingIcon = { Icon(painterResource(R.drawable.ic_sort), contentDescription = null, modifier = Modifier.size(18.dp)) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            ShoppingView.OFFERED.forEach { option ->
                DropdownMenuItem(
                    text = { Text(stringResource(viewName(option))) },
                    trailingIcon = { if (option == view.shown) Icon(painterResource(R.drawable.ic_check), contentDescription = null) },
                    onClick = {
                        open = false
                        onView(option)
                    },
                )
            }
        }
    }
}

/** The aisles as radio rows; picking one moves the selection there. */
@Composable
internal fun MoveDialog(onDismiss: () -> Unit, onMove: (Aisle) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.shopping_move_title)) },
        text = {
            Column(Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
                Aisle.entries.forEach { aisle ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(selected = false, role = Role.RadioButton) { onMove(aisle) },
                    ) {
                        RadioButton(selected = false, onClick = null)
                        Text(stringResource(aisleName(aisle)), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** The views before Phase 8.17 show as By aisle. */
@StringRes
fun viewName(view: ShoppingView): Int = when (view.shown) {
    ShoppingView.A_TO_Z -> R.string.shopping_view_a_to_z
    else -> R.string.shopping_view_aisle
}

@StringRes
fun aisleName(aisle: Aisle): Int = when (aisle) {
    Aisle.PRODUCE -> R.string.aisle_produce
    Aisle.MEAT_FISH -> R.string.aisle_meat_fish
    Aisle.DAIRY_EGGS -> R.string.aisle_dairy_eggs
    Aisle.BAKERY -> R.string.aisle_bakery
    Aisle.PANTRY -> R.string.aisle_pantry
    Aisle.SPICES -> R.string.aisle_spices
    Aisle.FROZEN -> R.string.aisle_frozen
    Aisle.DRINKS -> R.string.aisle_drinks
    Aisle.HOUSEHOLD -> R.string.aisle_household
    Aisle.OTHER -> R.string.aisle_other
}

/** One field, as Forkcast's rename dialog. Save is off while the field is blank. */
@Composable
internal fun ItemTextDialog(title: Int, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(MAX_TEXT) },
                label = { Text(stringResource(R.string.shopping_item_label)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        },
        confirmButton = { TextButton(onClick = { onSave(text) }, enabled = text.isNotBlank()) { Text(stringResource(R.string.shopping_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private const val MAX_TEXT = 200

/**
 * A recipe that's already on the list (Phase 8.17): Add again adds its amounts to what's there, Skip adds nothing. The
 * Library asks once for every selected recipe already on it.
 */
@Composable
fun AlreadyOnListDialog(title: String, body: String, onAddAgain: () -> Unit, onSkip: () -> Unit) {
    AlertDialog(
        onDismissRequest = onSkip,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = { TextButton(onClick = onAddAgain) { Text(stringResource(R.string.shopping_add_again)) } },
        dismissButton = { TextButton(onClick = onSkip) { Text(stringResource(R.string.shopping_skip)) } },
    )
}
