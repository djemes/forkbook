package app.forkbook.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.domain.cooking.CookingLine
import app.forkbook.core.domain.cooking.CookingLines
import app.forkbook.core.domain.cooking.LineParts
import app.forkbook.core.model.GramsSource
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.NutrientUnit
import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.UnitSystem
import app.forkbook.ui.common.ServingsSlider
import app.forkbook.ui.cooking.cookingLineText
import app.forkbook.ui.cooking.lineAmountText
import app.forkbook.ui.cooking.lineWeightText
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
        // The cart sits in the heading (Phase 8.17): one tap from any line, and no button after a long list.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { SectionTitle(stringResource(R.string.recipe_ingredients)) }
            if (ingredients.isNotEmpty()) {
                IconButton(onClick = actions.onAddToShopping, modifier = Modifier.padding(top = 8.dp)) {
                    Icon(
                        painterResource(R.drawable.ic_add_shopping_cart),
                        contentDescription = stringResource(R.string.shopping_add_to_list),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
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
                    // A page built without its lines (a preview) works them out at the recipe's own servings.
                    val shown = key(ingredient) {
                        state.lines[ingredient.id] ?: remember(ingredient) { CookingLines.line(ingredient, 1.0, UnitSystem.AS_WRITTEN, withParts = true) }
                    }
                    IngredientLine(shown)
                    line?.let { MatchLine(it) }
                }
            }
        }
    }
}

/**
 * One line in its parts (Phase 8.17): amount and food as written, other choices, then how it's cut and its flags in
 * lighter text, and a note under it in small text. A line the parts can't hold is shown as written. A line the slider
 * changed has the recipe's own words under it, as cooking mode does (CK-8).
 */
@Composable
private fun IngredientLine(line: CookingLine) {
    val parts = line.parts
    val text = when {
        parts != null -> partsText(line, parts)
        line.changed -> cookingLineText(line)
        else -> AnnotatedString(line.original)
    }
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
    parts?.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    if (line.changed) {
        Text(stringResource(R.string.cooking_as_written, line.original), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun partsText(line: CookingLine, parts: LineParts): AnnotatedString {
    val amount = if (line.changed) lineAmountText(line) else parts.writtenAmount
    val weight = lineWeightText(line)
    val alternatives = parts.alternatives.map { stringResource(R.string.ingredient_or, it) }
    val separator = stringResource(R.string.ingredient_part_separator)
    val toTaste = stringResource(R.string.ingredient_to_taste).takeIf { parts.toTaste }
    val optional = stringResource(R.string.ingredient_optional).takeIf { parts.optional }
    val muted = SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)
    return buildAnnotatedString {
        if (amount != null) {
            // Stressed only when the slider changed it, as before format 2.
            if (line.changed) withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(amount) } else append(amount)
            append(" ")
        }
        append(parts.name)
        (alternatives + listOfNotNull(weight)).forEach { append(" $it") }
        withStyle(muted) {
            listOfNotNull(parts.preparation, toTaste).forEach { append(separator + it) }
            optional?.let { append(" $it") }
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
