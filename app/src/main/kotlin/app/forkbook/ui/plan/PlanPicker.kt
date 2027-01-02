package app.forkbook.ui.plan

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.domain.plan.MealRoom
import app.forkbook.core.domain.plan.PlanFit
import app.forkbook.core.domain.taste.RecipeCheck
import app.forkbook.core.model.PlannedCook
import app.forkbook.core.model.RecipeSummary
import app.forkbook.ui.library.rowNutrition
import app.forkbook.ui.recipe.CoverImage
import app.forkbook.ui.recipe.ratingLabel
import java.time.LocalDate

/** The Library for one meal (PLAN-4): what fits its room first, loved recipes on top. [choices] is null while it loads. */
@Composable
internal fun RecipePickerContent(
    subtitle: String,
    room: MealRoom,
    choices: PlanFit.Choices?,
    searching: Boolean,
    onSearch: (String) -> Unit,
    checks: Map<String, RecipeCheck> = emptyMap(),
    onPick: (RecipeSummary) -> Unit,
) {
    // Typed here first: the list's answer comes a moment later, as in the Library's search.
    var text by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxWidth().fillMaxHeight(SHEET_HEIGHT).imePadding().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SheetTitle(stringResource(R.string.plan_choose_recipe), subtitle)
        SearchField(text) {
            text = it
            onSearch(it)
        }
        if (choices == null) return@Column
        if (choices.isEmpty) {
            Muted(stringResource(if (searching) R.string.plan_pick_none else R.string.plan_pick_empty), Modifier.padding(vertical = 16.dp))
            return@Column
        }
        val limits = roomText(room)
        val fitsTitle = stringResource(R.string.plan_fits)
        val othersTitle = stringResource(R.string.plan_others)
        LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
            if (limits != null) {
                item(key = "fits") {
                    Column(Modifier.padding(top = 8.dp, bottom = 4.dp)) {
                        PartTitle(fitsTitle)
                        Muted(limits)
                        if (choices.fits.isEmpty()) Muted(stringResource(R.string.plan_fits_none))
                    }
                }
            }
            recipes(choices.fits, checks, onPick)
            if (limits != null && choices.others.isNotEmpty()) item(key = "others") { PartTitle(othersTitle, Modifier.padding(top = 16.dp, bottom = 4.dp)) }
            recipes(choices.others, checks, onPick)
        }
    }
}

private fun LazyListScope.recipes(recipes: List<RecipeSummary>, checks: Map<String, RecipeCheck>, onPick: (RecipeSummary) -> Unit) {
    items(recipes, key = { it.id }) { recipe -> RecipeRow(recipe, check = checks[recipe.id]) { onPick(recipe) } }
}

/** A recipe to choose: its numbers for one serving, its rating, and what speaks against it. [servings] is how many are suggested, when it isn't one. */
@Composable
internal fun RecipeRow(recipe: RecipeSummary, servings: Double = 1.0, note: String? = null, check: RecipeCheck? = null, onPick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onPick)
            .padding(vertical = 8.dp),
    ) {
        CoverImage(recipe.coverImagePath, Modifier.size(48.dp), corner = 10.dp, iconSize = 20.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(recipe.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            rowNutrition(recipe)?.let { Muted(it) }
            if (servings != 1.0) Muted(servingsText(servings))
            CheckWarning(check)
            note?.let { Muted(it) }
            recipe.rating?.let { Text(stringResource(ratingLabel(it)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
private fun SearchField(text: String, onText: (String) -> Unit) {
    TextField(
        value = text,
        onValueChange = onText,
        singleLine = true,
        placeholder = { Text(stringResource(R.string.plan_pick_search)) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
        trailingIcon = {
            if (text.isNotEmpty()) {
                IconButton(onClick = { onText("") }) { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.library_search_clear)) }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        shape = RoundedCornerShape(28.dp),
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
    )
}

/** The week's recipes for the shopping list (PLAN-7): each once, at the servings it makes. */
@Composable
internal fun ShopWeekContent(choices: List<ShopChoice>, today: LocalDate, onAdd: (List<PlannedCook>) -> Unit) {
    var ticked by rememberSaveable(choices.map { it.cook.id }) { mutableStateOf(choices.filter { it.ticked }.map { it.cook.id }) }
    SheetColumn(stringResource(R.string.plan_shop_title)) {
        if (choices.isEmpty()) {
            Muted(stringResource(R.string.plan_shop_empty))
            return@SheetColumn
        }
        Muted(stringResource(R.string.plan_shop_body))
        choices.forEach { choice ->
            val cook = choice.cook
            val on = choice.onList || cook.id in ticked
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .toggleable(value = on, enabled = !choice.onList, role = Role.Checkbox) { ticked = if (it) ticked + cook.id else ticked - cook.id },
            ) {
                Checkbox(checked = on, onCheckedChange = null, enabled = !choice.onList, modifier = Modifier.padding(end = 12.dp))
                Column(Modifier.weight(1f)) {
                    Text(cook.title, style = MaterialTheme.typography.bodyLarge)
                    Muted(stringResource(R.string.plan_two, dayHeading(cook.date, today), servingsText(cook.servings)))
                    when {
                        choice.onList -> Muted(stringResource(R.string.plan_shop_on_list))
                        choice.recipeOnList -> Muted(stringResource(R.string.plan_shop_recipe_on_list))
                    }
                }
            }
        }
        val picked = choices.map { it.cook }.filter { it.id in ticked }
        PlanButton(pluralStringResource(R.plurals.plan_shop_add, picked.size, picked.size), enabled = picked.isNotEmpty()) { onAdd(picked) }
    }
}

private const val SHEET_HEIGHT = 0.9f
