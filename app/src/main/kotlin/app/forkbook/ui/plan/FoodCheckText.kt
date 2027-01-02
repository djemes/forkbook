package app.forkbook.ui.plan

import android.icu.text.ListFormatter
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.data.plan.CheckedRecipe
import app.forkbook.core.domain.taste.FoundFood
import app.forkbook.core.domain.taste.RecipeCheck
import app.forkbook.core.model.CuisineGroup
import app.forkbook.core.model.DietRule
import app.forkbook.core.model.FoodGroup
import app.forkbook.core.model.TasteRule
import app.forkbook.core.model.TasteSubject
import app.forkbook.core.model.TypeGroup
import app.forkbook.ui.library.cuisineName
import app.forkbook.ui.library.typeName

// What a recipe's check says (PLAN-15, PLAN-16): what was found and what couldn't be read, never that a recipe is free of something.

@Suppress("CyclomaticComplexMethod") // A name for each kind of food.
@StringRes
internal fun foodName(group: FoodGroup): Int = when (group) {
    FoodGroup.MILK -> R.string.food_milk
    FoodGroup.EGGS -> R.string.food_eggs
    FoodGroup.FISH -> R.string.food_fish
    FoodGroup.SHELLFISH -> R.string.food_shellfish
    FoodGroup.TREE_NUTS -> R.string.food_tree_nuts
    FoodGroup.PEANUTS -> R.string.food_peanuts
    FoodGroup.WHEAT -> R.string.food_wheat
    FoodGroup.SOY -> R.string.food_soy
    FoodGroup.SESAME -> R.string.food_sesame
    FoodGroup.POULTRY -> R.string.food_poultry
    FoodGroup.BEEF -> R.string.food_beef
    FoodGroup.PORK -> R.string.food_pork
    FoodGroup.LAMB -> R.string.food_lamb
    FoodGroup.OTHER_MEAT -> R.string.food_other_meat
    FoodGroup.GELATIN -> R.string.food_gelatin
    FoodGroup.HONEY -> R.string.food_honey
    FoodGroup.BEANS -> R.string.food_beans
}

/** A taste by itself, as on a chip: "Peanuts", "Italian", or a food as it was typed. */
@Composable
internal fun tasteName(rule: TasteRule): String {
    val name = when (rule.subject) {
        TasteSubject.FOOD -> rule.foodGroup?.let(::foodName)
        TasteSubject.CUISINE -> CuisineGroup.entries.firstOrNull { it.name == rule.value }?.let(::cuisineName)
        TasteSubject.TYPE -> TypeGroup.entries.firstOrNull { it.name == rule.value }?.let(::typeName)
    }
    return name?.let { stringResource(it) } ?: rule.value
}

/** The same inside a sentence: "peanuts". Typed words stay as they were typed. */
@Composable
internal fun tasteInSentence(rule: TasteRule): String =
    tasteName(rule).let { if (rule.foodGroup != null) it.lowercase(LocalConfiguration.current.locales[0]) else it }

@Composable
internal fun listText(names: List<String>): String = ListFormatter.getInstance(LocalConfiguration.current.locales[0]).format(names)

@StringRes
internal fun dietName(rule: DietRule): Int = when (rule) {
    DietRule.VEGETARIAN -> R.string.diet_vegetarian
    DietRule.VEGAN -> R.string.diet_vegan
    DietRule.PESCATARIAN -> R.string.diet_pescatarian
}

@StringRes
private fun dietBroken(rule: DietRule): Int = when (rule) {
    DietRule.VEGETARIAN -> R.string.check_not_vegetarian
    DietRule.VEGAN -> R.string.check_not_vegan
    DietRule.PESCATARIAN -> R.string.check_not_pescatarian
}

/** "Has peanuts: peanut butter", or "Has salmon" when that's the ingredient itself. */
@Composable
private fun foundText(found: FoundFood): String {
    val food = tasteInSentence(found.rule)
    return if (found.ingredient.equals(food, ignoreCase = true)) stringResource(R.string.check_has, food) else stringResource(R.string.check_has_in, food, found.ingredient)
}

/** What speaks against a recipe, each on its own line; empty when nothing was found. */
@Composable
private fun foundLines(check: RecipeCheck): List<String> =
    listOfNotNull(check.breaks?.let { stringResource(dietBroken(it), listText(check.against)) }) + check.never.map { foundText(it) }

/** On a planned meal or in the picker: only when something was found. */
@Composable
internal fun CheckWarning(check: RecipeCheck?, modifier: Modifier = Modifier) {
    if (check?.isOut == true) foundLines(check).forEach { Warning(it, modifier) }
}

/** On the recipe's page, while a diet style or a "Never use" food is set: what was found, what wasn't, and what couldn't be read. */
@Composable
internal fun FoodCheckCard(checked: CheckedRecipe, modifier: Modifier = Modifier) {
    val check = checked.check
    val found = check.never.map { it.rule }
    val rest = checked.never.filter { it !in found }.map { tasteInSentence(it) }
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(16.dp),
    ) {
        PartTitle(stringResource(R.string.check_title))
        CheckWarning(check)
        checked.diet?.takeIf { check.breaks == null }?.let { Muted(stringResource(R.string.check_diet_clear, stringResource(dietName(it)))) }
        if (rest.isNotEmpty()) Muted(stringResource(R.string.check_none_found, listText(rest)))
        if (check.unread.isNotEmpty()) Muted(stringResource(R.string.check_unsure, listText(check.unread)))
        Muted(stringResource(R.string.check_labels))
    }
}
