package app.forkbook.ui.detail

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.domain.groups.GroupSignals
import app.forkbook.core.domain.groups.RecipeGrouper
import app.forkbook.core.model.CuisineGroup
import app.forkbook.core.model.GroupCorrection
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.RecipeGroups
import app.forkbook.core.model.TypeGroup
import app.forkbook.ui.library.cuisineName
import app.forkbook.ui.library.sortedCuisines
import app.forkbook.ui.library.typeName

/**
 * "Change group" (LIB-12): a cuisine and a type, each Automatic (with what Forkbook worked out) or one of the groups.
 * Radio rows like Move to aisle; Save stores only a correction.
 */
@Composable
fun ChangeGroupDialog(recipe: Recipe, onDismiss: () -> Unit, onSave: (GroupCorrection) -> Unit) {
    val guess = remember(recipe) { RecipeGrouper.detect(GroupSignals.of(recipe)) }
    var cuisineId by rememberSaveable { mutableStateOf(recipe.groupCorrection.cuisine?.id) }
    var typeId by rememberSaveable { mutableStateOf(recipe.groupCorrection.type?.id) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.recipe_change_group)) },
        text = {
            ChangeGroupChoices(
                guess,
                CuisineGroup.fromId(cuisineId),
                TypeGroup.fromId(typeId),
                onCuisine = { cuisineId = it?.id },
                onType = { typeId = it?.id },
                modifier = Modifier.verticalScroll(rememberScrollState()),
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(GroupCorrection(CuisineGroup.fromId(cuisineId), TypeGroup.fromId(typeId))) }) {
                Text(stringResource(R.string.editor_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** The dialog's body: Automatic with the guess, then every group, for cuisine and then type. Null is Automatic. */
@Composable
@Suppress("LongParameterList") // Two choices, each with its setter.
internal fun ChangeGroupChoices(
    guess: RecipeGroups,
    cuisine: CuisineGroup?,
    type: TypeGroup?,
    onCuisine: (CuisineGroup?) -> Unit,
    onType: (TypeGroup?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cuisines = sortedCuisines(CuisineGroup.entries)
    Column(modifier) {
        Text(stringResource(R.string.group_dialog_text), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 8.dp))
        Heading(stringResource(R.string.filter_section_cuisine))
        Column(Modifier.selectableGroup()) {
            Choice(stringResource(R.string.group_automatic, stringResource(cuisineName(guess.cuisine))), cuisine == null) { onCuisine(null) }
            cuisines.forEach { g -> Choice(stringResource(cuisineName(g)), cuisine == g) { onCuisine(g) } }
        }
        Heading(stringResource(R.string.filter_section_type))
        Column(Modifier.selectableGroup()) {
            Choice(stringResource(R.string.group_automatic, stringResource(typeName(guess.type))), type == null) { onType(null) }
            TypeGroup.entries.forEach { g -> Choice(stringResource(typeName(g)), type == g) { onType(g) } }
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp).semantics { heading() },
    )
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
    }
}
