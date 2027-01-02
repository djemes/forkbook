package app.forkbook.ui.plan

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.domain.plan.RankedRecipe
import app.forkbook.core.model.PlannedMeal
import app.forkbook.core.model.SwapReason

/** What a swap's sheet can ask for. */
internal data class SwapActions(
    val onReason: (SwapReason) -> Unit = {},
    val onDisliked: (String) -> Unit = {},
    val onPick: (RankedRecipe) -> Unit = {},
    val onAll: () -> Unit = {},
)

@StringRes
private fun reasonName(reason: SwapReason): Int = when (reason) {
    SwapReason.NOT_IN_THE_MOOD -> R.string.swap_mood
    SwapReason.TOO_LONG -> R.string.swap_long
    SwapReason.INGREDIENT -> R.string.swap_ingredient
    SwapReason.HAD_RECENTLY -> R.string.swap_recent
}

/** Another recipe for a planned meal (PLAN-17). Saying why is optional, and only an ingredient says anything about taste. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SwapContent(meal: PlannedMeal, ui: SwapUi, state: PlanUiState, actions: SwapActions) {
    SheetColumn(stringResource(R.string.plan_swap_title, meal.title), mealAndDay(meal.meal, meal.date, state.today)) {
        PartTitle(stringResource(R.string.swap_why))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SwapReason.entries.forEach { reason ->
                FilterChip(selected = ui.why.reason == reason, onClick = { actions.onReason(reason) }, label = { Text(stringResource(reasonName(reason))) })
            }
        }
        if (ui.why.reason == SwapReason.INGREDIENT && ui.ingredients.isNotEmpty()) {
            PartTitle(stringResource(R.string.swap_which))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ui.ingredients.forEach { food -> FilterChip(selected = ui.why.food == food, onClick = { actions.onDisliked(food) }, label = { Text(food) }) }
            }
        }
        PartTitle(stringResource(R.string.swap_options), Modifier.padding(top = 8.dp))
        val options = ui.options
        when {
            options == null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            options.isEmpty() -> Muted(stringResource(R.string.swap_none))
            else -> options.take(SHOWN).forEach { option ->
                val unread = option.check.unread.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.check_unsure, listText(it)) }
                RecipeRow(option.recipe, optionNumbers(option), unread) { actions.onPick(option) }
            }
        }
        SheetRow(R.drawable.ic_menu_book, stringResource(R.string.swap_all), onClick = actions.onAll)
    }
}

/** What the plan would show: "0.75 servings · 508 kcal · 33 g protein". */
@Composable
private fun optionNumbers(option: RankedRecipe): String? {
    val numbers = numbersText(option.of.numbers * option.servings)
    if (option.servings == 1.0) return numbers
    val servings = servingsText(option.servings)
    return numbers?.let { stringResource(R.string.plan_two, servings, it) } ?: servings
}

/** Enough to choose from; the whole Library is a tap away. */
private const val SHOWN = 6
