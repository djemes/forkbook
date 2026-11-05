package app.forkbook.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.model.GramsSource
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.NutrientUnit
import app.forkbook.core.model.NutritionStatus
import app.forkbook.ui.common.ServingsSlider
import app.forkbook.ui.cooking.cookingLineText
import app.forkbook.ui.nutrition.LineNutrition
import app.forkbook.ui.nutrition.LineState
import app.forkbook.ui.nutrition.NutrientText
import app.forkbook.ui.nutrition.NutritionView
import app.forkbook.ui.nutrition.StatusBadge
import app.forkbook.ui.nutrition.nutrientText

/** The calories at a glance, with their status (NUT-5). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NutritionSummary(view: NutritionView) {
    val status = view.result.status
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (status != NutritionStatus.UNAVAILABLE) {
            val kcal = nutrientText(NutrientKey.ENERGY_KCAL, view.result[NutrientKey.ENERGY_KCAL], short = false)
            Text(stringResource(R.string.nutrition_summary_kcal, kcal), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        }
        StatusBadge(status)
    }
}

/**
 * The ingredients at the servings the slider shows (Phase 4.6). A line the slider changed shows the recipe's own words
 * under it, as cooking mode does (CK-8); the stored text never changes (rule 13).
 */
@Composable
internal fun Ingredients(state: DetailUiState, actions: DetailActions) {
    val recipe = state.recipe ?: return
    val ingredients = recipe.ingredients
    val lines = state.nutrition?.lines
    val onChooseFood = actions.onChooseFood
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(stringResource(R.string.recipe_ingredients))
        if (ingredients.isNotEmpty()) ServingsControls(state, actions)
        if (ingredients.isEmpty()) Placeholder(stringResource(R.string.recipe_no_ingredients))
        state.headingHint?.let { HeadingHint(it, actions) }
        var group: String? = null
        ingredients.forEach { ingredient ->
            if (ingredient.groupLabel != group) {
                group = ingredient.groupLabel
                group?.let { GroupTitle(it) }
            }
            val line = lines?.get(ingredient.id)
            // "Not counted" lines are left out on purpose: a food wouldn't change anything.
            val canChoose = line != null && line.state != LineState.NOT_COUNTED
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (canChoose) {
                            Modifier
                                .heightIn(min = MIN_TOUCH_HEIGHT)
                                .clickable(role = Role.Button, onClickLabel = stringResource(R.string.picker_title)) { onChooseFood(ingredient.id) }
                        } else {
                            Modifier
                        },
                    ),
            ) {
                Text(stringResource(R.string.ingredient_bullet), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
                Column {
                    val shown = state.lines[ingredient.id]?.takeIf { it.changed }
                    if (shown != null) {
                        Text(cookingLineText(shown), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            stringResource(R.string.cooking_as_written, shown.original),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(ingredient.originalText, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                    }
                    line?.let { MatchLine(it) }
                }
            }
        }
        if (ingredients.isNotEmpty()) {
            OutlinedButton(onClick = actions.onAddToShopping, modifier = Modifier.heightIn(min = MIN_TOUCH_HEIGHT)) {
                Icon(painterResource(R.drawable.ic_add_shopping_cart), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.shopping_add_to_list))
            }
        }
    }
}

/**
 * "'Toppings' looks like a heading. Make it a group?" (Phase 8.8): for a line an import left that reads like a group's
 * heading. Make it a group turns it into one; Keep leaves it a line and the hint doesn't come back for it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeadingHint(text: String, actions: DetailActions) {
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(12.dp))
            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
    ) {
        Text(stringResource(R.string.heading_hint, text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End), modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = actions.onKeepHeading, modifier = Modifier.heightIn(min = MIN_TOUCH_HEIGHT)) { Text(stringResource(R.string.heading_hint_keep)) }
            TextButton(onClick = actions.onMakeGroup, modifier = Modifier.heightIn(min = MIN_TOUCH_HEIGHT)) { Text(stringResource(R.string.heading_hint_make)) }
        }
    }
}

/** The slider, "Save as default servings" when it applies, and the note a scaled recipe needs. */
@Composable
private fun ServingsControls(state: DetailUiState, actions: DetailActions) {
    val recipe = state.recipe ?: return
    ServingsSlider(state.servings, recipe.servings, actions.onServings)
    if (state.canSaveDefault) {
        TextButton(onClick = actions.onSaveDefaultServings, modifier = Modifier.heightIn(min = MIN_TOUCH_HEIGHT)) {
            Text(stringResource(R.string.servings_save_default))
        }
    }
    if (state.scaled) {
        Text(stringResource(R.string.cooking_scaled_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Which food a line counts as, or what it still needs (NUT-3, NUT-4). */
@Composable
private fun MatchLine(line: LineNutrition) {
    val needsWork = line.state == LineState.NEEDS_FOOD || line.state == LineState.NEEDS_AMOUNT
    val food = line.foodName.orEmpty()
    val text = when (line.state) {
        LineState.MATCHED -> stringResource(R.string.ingredient_match, food, weightText(line))
        LineState.NEEDS_FOOD -> stringResource(R.string.ingredient_needs_food)
        LineState.NEEDS_AMOUNT -> stringResource(R.string.ingredient_match, food, stringResource(R.string.ingredient_needs_amount))
        LineState.NOT_COUNTED -> stringResource(R.string.ingredient_not_counted)
    }
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = if (needsWork) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun weightText(line: LineNutrition): String {
    val locale = LocalConfiguration.current.locales[0]
    val grams = stringResource(R.string.unit_g, NutrientText.number(line.grams ?: 0.0, NutrientUnit.G, locale))
    return when (line.gramsSource) {
        GramsSource.USER -> stringResource(R.string.ingredient_weight_yours, grams)
        // An AI's guess at the amount, until the user types the weight (NUT-4, CLAUDE.md rule 2).
        GramsSource.AI_ESTIMATE -> stringResource(R.string.ingredient_weight_estimate, grams)
        else -> grams
    }
}

private val MIN_TOUCH_HEIGHT = 48.dp
