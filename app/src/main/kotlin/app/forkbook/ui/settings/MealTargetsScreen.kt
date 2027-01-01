package app.forkbook.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.R
import app.forkbook.core.domain.UnitConversions
import app.forkbook.core.model.EnergyUnit
import app.forkbook.core.model.MealTargetWords
import app.forkbook.core.model.NutrientKey
import app.forkbook.ui.format.Formats
import app.forkbook.ui.nutrition.LocalEnergyUnit
import app.forkbook.ui.nutrition.amountText
import app.forkbook.ui.nutrition.nutrientNameRes
import java.util.Locale
import kotlin.math.roundToInt

/** One word Ask reads without a number, and the measure it sets (SET-5). [key] is null for time. */
enum class TargetWord(@StringRes val title: Int, val key: NutrientKey?, val goal: Boolean, val range: ClosedFloatingPointRange<Double>) {
    LIGHT(R.string.targets_word_light, NutrientKey.ENERGY_KCAL, goal = false, range = 50.0..5_000.0),
    HIGH_PROTEIN(R.string.targets_word_high_protein, NutrientKey.PROTEIN_G, goal = true, range = 1.0..500.0),
    LOW_CARB(R.string.targets_word_low_carb, NutrientKey.CARBS_G, goal = false, range = 1.0..500.0),
    LOW_FAT(R.string.targets_word_low_fat, NutrientKey.FAT_G, goal = false, range = 1.0..500.0),
    QUICK(R.string.targets_word_quick, key = null, goal = false, range = 1.0..1_440.0),
    ;

    /** kcal, grams or minutes (CLAUDE.md rule 13). */
    fun amount(words: MealTargetWords): Double = when (this) {
        LIGHT -> words.light
        HIGH_PROTEIN -> words.highProtein
        LOW_CARB -> words.lowCarb
        LOW_FAT -> words.lowFat
        QUICK -> words.quick.toDouble()
    }

    fun default(): Double = amount(MealTargetWords())

    fun isCustom(words: MealTargetWords): Boolean = when (this) {
        LIGHT -> words.lightKcal != null
        HIGH_PROTEIN -> words.highProteinG != null
        LOW_CARB -> words.lowCarbG != null
        LOW_FAT -> words.lowFatG != null
        QUICK -> words.quickMinutes != null
    }

    /** [amount] in kcal, grams or minutes; null brings the default back. */
    fun set(words: MealTargetWords, amount: Double?): MealTargetWords = when (this) {
        LIGHT -> words.copy(lightKcal = amount)
        HIGH_PROTEIN -> words.copy(highProteinG = amount)
        LOW_CARB -> words.copy(lowCarbG = amount)
        LOW_FAT -> words.copy(lowFatG = amount)
        QUICK -> words.copy(quickMinutes = amount?.roundToInt())
    }

    companion object {
        val NUTRITION = listOf(LIGHT, HIGH_PROTEIN, LOW_CARB, LOW_FAT)
    }
}

@Composable
fun MealTargetsRoute(onBack: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    settings?.let { s -> MealTargetsScreen(s.mealTargets, { word, amount -> viewModel.setMealTarget(word, amount) }, onBack) }
}

/**
 * Settings › Meal targets (SET-5), Forkcast's Daily targets page: what Ask's words mean when they come without a
 * number. Goal or Limit is a word, not a color; a changed row shows a custom chip and its default.
 */
@Composable
fun MealTargetsScreen(words: MealTargetWords, onSet: (TargetWord, Double?) -> Unit, onBack: () -> Unit) {
    var editing by rememberSaveable { mutableStateOf<TargetWord?>(null) }
    SettingsScaffold(title = stringResource(R.string.settings_meal_targets), onBack = onBack) {
        Text(stringResource(R.string.targets_body), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp))
        Section(R.string.targets_section_nutrition, TargetWord.NUTRITION, words) { editing = it }
        Section(R.string.targets_section_time, listOf(TargetWord.QUICK), words) { editing = it }
    }
    editing?.let { word ->
        TargetDialog(word, words, onSave = { onSet(word, it); editing = null }, onDismiss = { editing = null })
    }
}

@Composable
private fun Section(@StringRes title: Int, rows: List<TargetWord>, words: MealTargetWords, onEdit: (TargetWord) -> Unit) {
    Text(
        stringResource(title),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp).semantics { heading() },
    )
    rows.forEach { word -> TargetRowView(word, words) { onEdit(word) } }
}

@Composable
private fun TargetRowView(word: TargetWord, words: MealTargetWords, onClick: () -> Unit) {
    val custom = word.isCustom(words)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(word.title), style = MaterialTheme.typography.bodyLarge)
            // Goal or limit is a word, not a color (CLAUDE.md rule 18).
            val kind = stringResource(R.string.targets_measure_kind, measureName(word), stringResource(if (word.goal) R.string.targets_goal else R.string.targets_limit))
            val sub = if (custom) stringResource(R.string.targets_with_default, kind, stringResource(R.string.targets_default, amountLabel(word, word.default()))) else kind
            Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(amountLabel(word, word.amount(words)), style = MaterialTheme.typography.labelLarge)
            if (custom) {
                Text(
                    stringResource(R.string.targets_custom),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(50))
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                )
            }
        }
    }
}

@Composable
private fun measureName(word: TargetWord): String =
    stringResource(word.key?.let { nutrientNameRes(it) } ?: R.string.targets_measure_time)

@Composable
private fun amountLabel(word: TargetWord, amount: Double): String {
    val locale = LocalConfiguration.current.locales[0]
    return word.key?.let { amountText(it, amount) } ?: Formats.duration(amount.toInt(), locale)
}

/** Typed in the unit the user reads: energy in kcal or kJ, stored as kcal (CLAUDE.md rule 13). */
@Composable
private fun TargetDialog(word: TargetWord, words: MealTargetWords, onSave: (Double?) -> Unit, onDismiss: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val kj = word.key == NutrientKey.ENERGY_KCAL && LocalEnergyUnit.current == EnergyUnit.KJ
    val toShown: (Double) -> Double = { if (kj) UnitConversions.kcalToKj(it) else it }
    val toBase: (Double) -> Double = { if (kj) UnitConversions.kjToKcal(it) else it }
    val unit = stringResource(
        when {
            word.key == null -> R.string.targets_unit_min
            word.key == NutrientKey.ENERGY_KCAL -> if (kj) R.string.targets_unit_kj else R.string.targets_unit_kcal
            else -> R.string.targets_unit_g
        },
    )
    var text by rememberSaveable(word) { mutableStateOf(Formats.editable(toShown(word.amount(words)).roundToInt().toDouble(), locale)) }
    val typed = Formats.parseNumber(text, locale)?.let(toBase)
    val valid = typed != null && typed in word.range
    val custom = word.isCustom(words)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(word.title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(
                        R.string.targets_kind_line,
                        measureName(word),
                        stringResource(if (word.goal) R.string.targets_kind_goal else R.string.targets_kind_limit),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(stringResource(R.string.targets_amount)) },
                    suffix = { Text(unit) },
                    isError = !valid,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!valid) {
                    Text(
                        stringResource(R.string.targets_invalid, shown(word.range.start, toShown, locale), shown(word.range.endInclusive, toShown, locale)),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text(stringResource(R.string.targets_default, amountLabel(word, word.default())), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = { typed?.let(onSave) }, enabled = valid) { Text(stringResource(R.string.targets_save)) } },
        dismissButton = {
            Row {
                if (custom) TextButton(onClick = { onSave(null) }) { Text(stringResource(R.string.targets_reset)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

private fun shown(value: Double, toShown: (Double) -> Double, locale: Locale): String = Formats.number(toShown(value).roundToInt().toDouble(), locale)
