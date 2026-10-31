package app.forkbook.ui.nutrition

import androidx.annotation.StringRes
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.domain.nutrition.NutritionCalculator
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.NutrientValue
import app.forkbook.core.model.NutritionStatus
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
            if (result.missingLines > 0) Missing(result, view.firstMissing, onFix)
            if (result.status != NutritionStatus.UNAVAILABLE) {
                TextButton(onClick = { all = !all }) {
                    Text(stringResource(if (all) R.string.nutrition_hide_nutrients else R.string.nutrition_all_nutrients))
                }
                AnimatedVisibility(all) { NutrientTable(values) }
            }
            if (view.stated.isNotEmpty()) Stated(view.stated)
            Text(stringResource(R.string.nutrition_source_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun BasisChooser(basis: NutritionBasis, onBasis: (NutritionBasis) -> Unit) {
    val options = listOf(
        NutritionBasis.SERVING to R.string.nutrition_basis_serving,
        NutritionBasis.RECIPE to R.string.nutrition_basis_recipe,
        NutritionBasis.PER_100G to R.string.nutrition_basis_100g,
    )
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, (b, label) ->
            SegmentedButton(
                selected = basis == b,
                onClick = { onBasis(b) },
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
                label = { Text(stringResource(label), maxLines = 1) },
            )
        }
    }
}

@Composable
private fun Energy(value: NutrientValue) {
    val text = nutrientText(NutrientKey.ENERGY_KCAL, value, short = false)
    Text(
        text,
        style = MaterialTheme.typography.displaySmall,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.semantics { contentDescription = nutrientSpoken(NutrientKey.ENERGY_KCAL, text) },
    )
}

@Composable
private fun nutrientSpoken(key: NutrientKey, text: String) = stringResource(R.string.nutrition_spoken, nutrientName(key), text)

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
                Bar(fraction = (energies[i] / total).toFloat(), color = bar)
            }
        }
    }
}

@Composable
private fun Bar(fraction: Float, color: Color) {
    Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(8.dp).clip(RoundedCornerShape(4.dp)).background(color))
    }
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

@Composable
private fun NutrientTable(values: Map<NutrientKey, NutrientValue>) {
    Column {
        NutrientKey.entries.filter { it != NutrientKey.WATER_G }.forEach { key ->
            val value = values[key] ?: NutrientValue.Unavailable
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Text(nutrientName(key), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                val incomplete = NutritionCalculator.isIncomplete(key, value)
                Text(
                    if (incomplete) stringResource(R.string.nutrition_incomplete) else nutrientText(key, value, short = true),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (incomplete || value.amount == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

/** The page's own numbers, beside Forkbook's and never mixed in (NUT-5). */
@Composable
private fun Stated(stated: Map<NutrientKey, Double>) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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

/** A tiny textual badge, like Forkcast's source badges. Color is never the only signal: the word is there. */
@Composable
fun StatusBadge(status: NutritionStatus, modifier: Modifier = Modifier) {
    val (container, content) = when (status) {
        NutritionStatus.CALCULATED -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        NutritionStatus.PARTIAL -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        NutritionStatus.STATED_BY_SOURCE, NutritionStatus.UNAVAILABLE ->
            MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(color = container, contentColor = content, shape = RoundedCornerShape(8.dp), modifier = modifier) {
        Text(stringResource(statusLabel(status)), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
    }
}

@StringRes
fun statusLabel(status: NutritionStatus): Int = when (status) {
    NutritionStatus.CALCULATED -> R.string.nutrition_status_calculated
    NutritionStatus.PARTIAL -> R.string.nutrition_status_partial
    NutritionStatus.STATED_BY_SOURCE -> R.string.nutrition_status_stated
    NutritionStatus.UNAVAILABLE -> R.string.nutrition_status_unavailable
}

/** "548 kcal", "at least 548 kcal" (partial), "—" (no data). [short] uses "≥" for tight rows. */
@Composable
fun nutrientText(key: NutrientKey, value: NutrientValue, short: Boolean): String {
    val amount = value.amount ?: return stringResource(R.string.nutrition_unavailable)
    val text = amountText(key, amount)
    return when (value.status) {
        NutritionStatus.PARTIAL -> stringResource(if (short) R.string.nutrition_at_least_short else R.string.nutrition_at_least, text)
        else -> text
    }
}

/** An amount in the nutrient's own unit, digits in the user's locale: "32 g", "410 mg", "2.4 µg". */
@Composable
fun amountText(key: NutrientKey, amount: Double): String {
    val locale = LocalConfiguration.current.locales[0]
    return stringResource(NutrientText.unitRes(key.unit), NutrientText.number(amount, key.unit, locale))
}

private const val KCAL_PER_G_PROTEIN = 4.0
private const val KCAL_PER_G_CARBS = 4.0
private const val KCAL_PER_G_FAT = 9.0
