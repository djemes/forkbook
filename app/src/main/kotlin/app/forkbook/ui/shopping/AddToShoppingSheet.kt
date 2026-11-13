package app.forkbook.ui.shopping

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.domain.cooking.CookingLine
import app.forkbook.core.domain.shopping.Shopping
import app.forkbook.core.model.Recipe
import app.forkbook.ui.cooking.cookingLineText
import app.forkbook.ui.format.Formats

/**
 * "Add to shopping list" from a recipe (SHOP-1): every line at the servings on the page, as the page shows it, ticked
 * except what most kitchens have and the pantry staples set to Hide ([hidden]). One full-width button adds the ticked
 * ones, with a line saying why it can't.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToShoppingSheet(
    recipe: Recipe,
    servings: Double,
    lines: Map<String, CookingLine>,
    onAdd: (Set<String>) -> Unit,
    onDismiss: () -> Unit,
    hidden: List<String> = emptyList(),
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        AddToShoppingContent(recipe, servings, lines, onAdd, hidden)
    }
}

@Composable
fun AddToShoppingContent(recipe: Recipe, servings: Double, lines: Map<String, CookingLine>, onAdd: (Set<String>) -> Unit, hidden: List<String> = emptyList()) {
    val locale = LocalConfiguration.current.locales[0]
    var ticked by rememberSaveable(recipe.id) { mutableStateOf(recipe.ingredients.filter { Shopping.startsTicked(it, hidden) }.map { it.id }) }
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
    ) {
        Text(stringResource(R.string.shopping_add_to_list), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        val servingsText = pluralStringResource(R.plurals.recipe_servings, Formats.pluralCount(servings), Formats.number(servings, locale))
        Text(
            stringResource(R.string.shopping_sheet_recipe, recipe.title, servingsText),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            stringResource(R.string.shopping_sheet_hint),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp, bottom = 2.dp),
        )
        var group: String? = null
        recipe.ingredients.forEach { ingredient ->
            if (ingredient.groupLabel != group) {
                group = ingredient.groupLabel
                group?.let {
                    Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
                }
            }
            val line = lines[ingredient.id]?.takeIf { it.changed }
            val checked = ingredient.id in ticked
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .toggleable(value = checked, role = Role.Checkbox) { on -> ticked = if (on) ticked + ingredient.id else ticked - ingredient.id }
                    .padding(vertical = 4.dp),
            ) {
                Checkbox(checked = checked, onCheckedChange = null, modifier = Modifier.padding(end = 12.dp))
                Text(
                    line?.let { cookingLineText(it) }?.text ?: ingredient.originalText,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (checked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (ticked.isEmpty()) {
            Text(
                stringResource(R.string.shopping_pick_one),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
        Button(
            onClick = { onAdd(ticked.toSet()) },
            enabled = ticked.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 56.dp),
        ) {
            Text(pluralStringResource(R.plurals.shopping_add_count, ticked.size, ticked.size))
        }
    }
}
