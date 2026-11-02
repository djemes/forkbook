package app.forkbook.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.domain.ask.AskFit
import app.forkbook.core.domain.ask.AskPart
import app.forkbook.core.domain.ask.AskPartKind
import app.forkbook.core.domain.ask.AskResults
import app.forkbook.core.domain.units.KitchenNumber
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.RecipeSummary
import app.forkbook.ui.format.Formats
import app.forkbook.ui.nutrition.amountText
import app.forkbook.ui.nutrition.statusLabel

/*
 * The Ask bar's results (Phase 6.1, DSC-1, DSC-2), in the words and shapes of Forkcast's "What fits" in
 * TodayBudgetSheet.kt: a small section title, neutral wording ("Higher protein first"), numbers per serving.
 */

/** Carbs and fat limits are read but not stored per recipe yet, so the Library can't apply them: no chip promises it. */
private val SHOWN = setOf(
    AskPartKind.KCAL_MAX,
    AskPartKind.PROTEIN_MIN,
    AskPartKind.TIME_MAX,
    AskPartKind.CUISINE,
    AskPartKind.MEAL,
    AskPartKind.WITHOUT,
    AskPartKind.SIMILAR,
)

/** What the request was understood as, one chip per part; × takes that part out of the text. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AskChips(ask: AskResults?, onRemove: (AskPart) -> Unit, modifier: Modifier = Modifier) {
    val parts = ask?.request?.parts?.filter { it.kind in SHOWN }.orEmpty()
    if (parts.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier) {
        parts.forEach { part ->
            val label = partLabel(part)
            val remove = stringResource(R.string.ask_remove, label)
            InputChip(
                selected = true,
                onClick = { onRemove(part) },
                label = { Text(label) },
                trailingIcon = { Icon(painterResource(R.drawable.ic_close), contentDescription = null, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.semantics { contentDescription = remove },
            )
        }
    }
}

@Composable
private fun partLabel(part: AskPart): String {
    val locale = LocalConfiguration.current.locales[0]
    val amount = part.amount ?: 0.0
    val words = part.words.orEmpty()
    return when (part.kind) {
        AskPartKind.KCAL_MAX -> stringResource(R.string.ask_at_most, amountText(NutrientKey.ENERGY_KCAL, amount))
        AskPartKind.PROTEIN_MIN -> stringResource(R.string.ask_at_least_protein, amountText(NutrientKey.PROTEIN_G, amount))
        AskPartKind.CARBS_MAX -> stringResource(R.string.ask_at_most, amountText(NutrientKey.CARBS_G, amount))
        AskPartKind.FAT_MAX -> stringResource(R.string.ask_at_most, amountText(NutrientKey.FAT_G, amount))
        AskPartKind.TIME_MAX -> stringResource(R.string.ask_at_most, Formats.duration(amount.toInt(), locale))
        AskPartKind.CUISINE, AskPartKind.MEAL -> words.replaceFirstChar { it.titlecase(locale) }
        AskPartKind.WITHOUT -> stringResource(R.string.ask_without, words)
        AskPartKind.SIMILAR -> stringResource(R.string.ask_similar, words)
    }
}

/** Forkcast's search hint, under an empty, focused field: what the Ask bar can take. */
@Composable
internal fun AskHint(modifier: Modifier = Modifier) {
    Text(
        stringResource(R.string.ask_examples),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

/** Forkcast's SectionTitle in the budget sheet. */
@Composable
internal fun AskSectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(top = 8.dp, bottom = 2.dp).semantics { heading() },
    )
}

/** "What fits in 650 kcal" and, with a protein target, "Higher protein first"; null when the request has neither. */
@Composable
internal fun askTitle(ask: AskResults): String? {
    val targets = ask.request.targets
    return when {
        targets.kcalMax != null -> stringResource(R.string.ask_fits_title, amountText(NutrientKey.ENERGY_KCAL, targets.kcalMax!!))
        targets.proteinMinG != null -> stringResource(R.string.ask_protein_first)
        else -> null
    }
}

/** The line under "What fits in …" when both apply. */
@Composable
internal fun askSubtitle(ask: AskResults): String? =
    if (ask.request.targets.kcalMax != null && ask.request.targets.proteinMinG != null) stringResource(R.string.ask_protein_first) else null

/** "Fits at ¾ serving", "Fits with the lighter version"; null when it fits as it is. */
@Composable
internal fun fitText(fit: AskFit?): String? = when (fit) {
    is AskFit.Portion -> {
        val locale = LocalConfiguration.current.locales[0]
        stringResource(R.string.ask_fits_at, Formats.kitchen(KitchenNumber.fraction(fit.portion, PORTION_DENOMINATORS), locale))
    }
    is AskFit.Lighter -> stringResource(R.string.ask_fits_lighter)
    AskFit.Whole, null -> null
}

private val PORTION_DENOMINATORS = listOf(2, 4)

/**
 * A row's numbers per serving (planning/DESIGN.md §5): "548 kcal · 42 g protein"; partial ones as lower bounds, "at least
 * 310 kcal · at least 9 g protein", or "at least 310 kcal · Partial" without protein. Null when there's nothing to show.
 */
@Composable
internal fun rowNutrition(recipe: RecipeSummary): String? {
    val kcal = recipe.kcalPerServing ?: return null
    val energy = amountText(NutrientKey.ENERGY_KCAL, kcal)
    return when (recipe.nutritionStatus) {
        NutritionStatus.CALCULATED -> recipe.proteinGPerServing
            ?.let { stringResource(R.string.library_row_nutrition, energy, amountText(NutrientKey.PROTEIN_G, it)) }
            ?: energy
        // Both numbers are lower bounds; "at least" says so, and the protein is what Ask ranks by.
        NutritionStatus.PARTIAL -> {
            val atLeast = stringResource(R.string.nutrition_at_least, energy)
            recipe.proteinGPerServing
                ?.let { stringResource(R.string.library_row_nutrition, atLeast, stringResource(R.string.nutrition_at_least, amountText(NutrientKey.PROTEIN_G, it))) }
                ?: stringResource(R.string.library_row_status, atLeast, stringResource(statusLabel(NutritionStatus.PARTIAL)))
        }
        NutritionStatus.STATED_BY_SOURCE -> stringResource(R.string.library_row_status, energy, stringResource(statusLabel(NutritionStatus.STATED_BY_SOURCE)))
        NutritionStatus.UNAVAILABLE, null -> null
    }
}
