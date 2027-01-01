package app.forkbook.ui.nutrition

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.domain.nutrition.DailyValues
import app.forkbook.core.domain.nutrition.NutritionCalculator
import app.forkbook.core.model.FoodSource
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.NutrientValue
import app.forkbook.core.model.NutritionStatus
import app.forkbook.ui.ai.aiErrorMessage
import app.forkbook.ui.common.rememberFill
import app.forkbook.ui.detail.AiMatchUi
import app.forkbook.ui.help.HelpEntry
import app.forkbook.ui.help.HelpLink
import app.forkbook.ui.help.HelpLinks
import app.forkbook.ui.theme.ForkbookTheme

/**
 * A recipe's nutrition (NUT-5…7), in Forkcast's visual language: calories with protein, carbs and fat bars,
 * then every nutrient. Partial values read "at least", missing ones "—", never 0.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NutritionPanel(
    view: NutritionView,
    basis: NutritionBasis,
    onBasis: (NutritionBasis) -> Unit,
    onFix: (String) -> Unit,
    modifier: Modifier = Modifier,
    aiMatch: AiMatchUi = AiMatchUi(),
    onAiMatch: () -> Unit = {},
) {
    var all by rememberSaveable { mutableStateOf(false) }
    val values = view.values(basis)
    val result = view.result
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(20.dp), modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.nutrition_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
                StatusBadge(result.status)
            }
            BasisChooser(basis, onBasis)
            if (result.status == NutritionStatus.UNAVAILABLE) {
                Text(stringResource(R.string.nutrition_none_counted), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Energy(values.getValue(NutrientKey.ENERGY_KCAL))
                MacroBars(values)
                if (basis == NutritionBasis.PER_100G && result.finalGrams == null) {
                    Text(stringResource(R.string.nutrition_per_100g_needs_weight), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (result.missingLines > 0) {
                Missing(result, view.firstMissing, onFix)
                AiMatch(aiMatch, onAiMatch)
            }
            if (result.status != NutritionStatus.UNAVAILABLE) {
                TextButton(onClick = { all = !all }) {
                    Text(stringResource(if (all) R.string.nutrition_hide_nutrients else R.string.nutrition_all_nutrients))
                }
                AnimatedVisibility(all) { NutrientTable(values) }
            }
            if (view.stated.isNotEmpty()) Stated(view.stated)
            Text(stringResource(R.string.nutrition_source_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            // Where the data came from, as Forkcast credits a food (LEGAL-3).
            if (view.lines.values.any { it.source == FoodSource.OFF }) {
                Text(stringResource(R.string.food_odbl), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** The editor's live preview: the same numbers as the panel, per serving, and nothing to choose (NUT-6). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NutritionPerServingCard(result: NutritionCalculator.Result, modifier: Modifier = Modifier) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(20.dp), modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.editor_nutrition_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
                StatusBadge(result.status)
            }
            if (result.status != NutritionStatus.UNAVAILABLE) {
                Energy(result[NutrientKey.ENERGY_KCAL])
                MacroBars(result.perServing)
            }
            if (result.missingLines > 0) {
                Text(
                    pluralStringResource(R.plurals.nutrition_missing, result.missingLines, result.missingLines, result.countedLines),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(stringResource(R.string.editor_nutrition_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Chips, not segments: three equal segments cut the labels off on a phone, worse at large text sizes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BasisChooser(basis: NutritionBasis, onBasis: (NutritionBasis) -> Unit) {
    val options = listOf(
        NutritionBasis.SERVING to R.string.nutrition_basis_serving,
        NutritionBasis.RECIPE to R.string.nutrition_basis_recipe,
        NutritionBasis.PER_100G to R.string.nutrition_basis_100g,
    )
    FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (b, label) ->
            FilterChip(selected = basis == b, onClick = { onBasis(b) }, label = { Text(stringResource(label)) })
        }
    }
}

@Composable
private fun Energy(value: NutrientValue) {
    val text = nutrientText(NutrientKey.ENERGY_KCAL, value, short = false)
    val spoken = nutrientSpoken(NutrientKey.ENERGY_KCAL, value, text)
    Text(
        text,
        style = MaterialTheme.typography.displaySmall,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.semantics { contentDescription = spoken },
    )
}

/** TalkBack gets "No data" for the "—" sighted users see. */
@Composable
private fun nutrientSpoken(key: NutrientKey, value: NutrientValue, text: String): String {
    val amount = if (value.amount == null) stringResource(R.string.nutrition_unavailable_description) else text
    return stringResource(R.string.nutrition_spoken, nutrientName(key), amount)
}

/** Protein, carbs and fat with bars sized by their share of energy (4, 4 and 9 kcal per gram). */
@Composable
private fun MacroBars(values: Map<NutrientKey, NutrientValue>) {
    val c = ForkbookTheme.colors
    val macros = listOf(
        Triple(NutrientKey.PROTEIN_G, c.protein, c.proteinText) to KCAL_PER_G_PROTEIN,
        Triple(NutrientKey.CARBS_G, c.carbs, c.carbsText) to KCAL_PER_G_CARBS,
        Triple(NutrientKey.FAT_G, c.fat, c.fatText) to KCAL_PER_G_FAT,
    )
    val energies = macros.map { (m, factor) -> (values[m.first]?.amount ?: 0.0) * factor }
    val total = energies.sum().takeIf { it > 0 } ?: 1.0
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        macros.forEachIndexed { i, (m, _) ->
            val (key, bar, textColor) = m
            val value = values[key] ?: NutrientValue.Unavailable
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    Text(nutrientName(key), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                    Text(nutrientText(key, value, short = true), style = MaterialTheme.typography.labelLarge, color = textColor)
                }
                Bar(fraction = (energies[i] / total).toFloat(), color = bar, key = key.name)
            }
        }
    }
}

/** Fills the first time it's on screen and eases to new values; only drawing updates per frame (planning/DESIGN.md §15). */
@Composable
private fun Bar(fraction: Float, color: Color, key: String) {
    val fill = rememberFill(fraction.coerceIn(0f, 1f), key)
    Box(
        Modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .then(fill.modifier)
            .drawBehind {
                val width = size.width * fill.fraction
                val left = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
                drawRoundRect(color, Offset(left, 0f), Size(width, size.height), CornerRadius(size.height / 2))
            },
    )
}

@Composable
private fun Missing(result: NutritionCalculator.Result, firstMissing: String?, onFix: (String) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(
            pluralStringResource(R.plurals.nutrition_missing, result.missingLines, result.missingLines, result.countedLines),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        firstMissing?.let { id -> TextButton(onClick = { onFix(id) }) { Text(stringResource(R.string.nutrition_fix)) } }
    }
}

/** "Let AI match the rest" (NUT-9): while it asks, and when no service answered, in the panel where it was tapped. */
@Composable
private fun AiMatch(state: AiMatchUi, onMatch: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }) {
        if (state.running) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(stringResource(R.string.nutrition_ai_asking), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Column
        }
        state.failure?.let { failure ->
            Text(
                LocalResources.current.aiErrorMessage(failure.error, failure.service ?: stringResource(R.string.ai_name_unknown)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
            HelpLink(failure.error?.let(HelpLinks::ai) ?: HelpEntry.AI_ODD_ANSWER)
        }
        OutlinedButton(onClick = onMatch, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(painterResource(R.drawable.ic_auto_awesome), contentDescription = null, modifier = Modifier.size(18.dp))
            Text(stringResource(R.string.nutrition_ai_match), modifier = Modifier.padding(start = 8.dp))
        }
        Text(stringResource(R.string.nutrition_ai_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun NutrientTable(values: Map<NutrientKey, NutrientValue>) {
    Column {
        val hasDailyValues = values.any { (key, value) -> key in DailyValues.reference && value.amount != null }
        NutrientKey.entries.filter { it != NutrientKey.WATER_G }.forEach { key ->
            val value = values[key] ?: NutrientValue.Unavailable
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Text(nutrientName(key), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                val incomplete = NutritionCalculator.isIncomplete(key, value)
                Text(
                    if (incomplete) stringResource(R.string.nutrition_incomplete) else nutrientWithDailyValue(key, value),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (incomplete || value.amount == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        if (hasDailyValues) {
            Text(
                stringResource(R.string.nutrient_dv_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

/** "Vitamin C 45 mg · 50%" (NUT-8). Other nutrients have no Daily Value here. */
@Composable
private fun nutrientWithDailyValue(key: NutrientKey, value: NutrientValue): String {
    val text = nutrientText(key, value, short = true)
    val percent = value.amount?.let { DailyValues.percent(key, it) } ?: return text
    return stringResource(R.string.nutrient_with_dv, text, percent)
}

/** The page's own numbers, beside Forkbook's and never mixed in (NUT-5). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Stated(stated: Map<NutrientKey, Double>) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.nutrition_stated_title), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            StatusBadge(NutritionStatus.STATED_BY_SOURCE)
        }
        NutrientKey.entries.filter { it in stated }.forEach { key ->
            Row(Modifier.fillMaxWidth()) {
                Text(nutrientName(key), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                Text(amountText(key, stated.getValue(key)), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(stringResource(R.string.nutrition_stated_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private const val KCAL_PER_G_PROTEIN = 4.0
private const val KCAL_PER_G_CARBS = 4.0
private const val KCAL_PER_G_FAT = 9.0
