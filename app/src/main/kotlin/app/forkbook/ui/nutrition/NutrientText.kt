package app.forkbook.ui.nutrition

import androidx.annotation.StringRes
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.domain.UnitConversions
import app.forkbook.core.model.EnergyUnit
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.NutrientUnit
import app.forkbook.core.model.NutrientValue
import app.forkbook.core.model.NutritionStatus
import java.text.NumberFormat
import java.util.Locale

/** How energy reads (SET-2). Stored in kcal; this only changes what's shown (CLAUDE.md rule 13). */
val LocalEnergyUnit = staticCompositionLocalOf { EnergyUnit.KCAL }

/** Names and numbers for nutrients. Same names as Forkcast (NUT-2); digits through the locale (CLAUDE.md rule 7). */
object NutrientText {

    @StringRes
    fun unitRes(unit: NutrientUnit): Int = when (unit) {
        NutrientUnit.KCAL -> R.string.unit_kcal
        NutrientUnit.G -> R.string.unit_g
        NutrientUnit.MG -> R.string.unit_mg
        NutrientUnit.UG -> R.string.unit_ug
    }

    /** kcal whole; grams with one decimal under 10; mg and µg with one decimal under 10. */
    fun number(amount: Double, unit: NutrientUnit, locale: Locale): String {
        val decimals = when (unit) {
            NutrientUnit.KCAL -> 0
            else -> if (amount < SMALL) 1 else 0
        }
        return NumberFormat.getNumberInstance(locale).apply {
            maximumFractionDigits = decimals
            minimumFractionDigits = 0
        }.format(amount)
    }

    private const val SMALL = 10.0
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
    if (key.unit == NutrientUnit.KCAL && LocalEnergyUnit.current == EnergyUnit.KJ) {
        return stringResource(R.string.unit_kj, NutrientText.number(UnitConversions.kcalToKj(amount), key.unit, locale))
    }
    return stringResource(NutrientText.unitRes(key.unit), NutrientText.number(amount, key.unit, locale))
}

@Composable
fun nutrientName(key: NutrientKey): String = stringResource(nutrientNameRes(key))

@Suppress("CyclomaticComplexMethod") // One branch per nutrient, nothing else (as in Forkcast).
@StringRes
fun nutrientNameRes(key: NutrientKey): Int = when (key) {
    NutrientKey.ENERGY_KCAL -> R.string.n_energy
    NutrientKey.PROTEIN_G -> R.string.n_protein
    NutrientKey.CARBS_G -> R.string.n_carbs
    NutrientKey.FAT_G -> R.string.n_fat
    NutrientKey.SAT_FAT_G -> R.string.n_sat_fat
    NutrientKey.TRANS_FAT_G -> R.string.n_trans_fat
    NutrientKey.MONO_FAT_G -> R.string.n_mono_fat
    NutrientKey.POLY_FAT_G -> R.string.n_poly_fat
    NutrientKey.CHOLESTEROL_MG -> R.string.n_cholesterol
    NutrientKey.FIBER_G -> R.string.n_fiber
    NutrientKey.SUGARS_G -> R.string.n_sugars
    NutrientKey.ADDED_SUGARS_G -> R.string.n_added_sugars
    NutrientKey.SODIUM_MG -> R.string.n_sodium
    NutrientKey.POTASSIUM_MG -> R.string.n_potassium
    NutrientKey.CALCIUM_MG -> R.string.n_calcium
    NutrientKey.IRON_MG -> R.string.n_iron
    NutrientKey.MAGNESIUM_MG -> R.string.n_magnesium
    NutrientKey.VITAMIN_A_UG -> R.string.n_vitamin_a
    NutrientKey.VITAMIN_C_MG -> R.string.n_vitamin_c
    NutrientKey.VITAMIN_D_UG -> R.string.n_vitamin_d
    NutrientKey.VITAMIN_B12_UG -> R.string.n_vitamin_b12
    NutrientKey.CAFFEINE_MG -> R.string.n_caffeine
    NutrientKey.ALCOHOL_G -> R.string.n_alcohol
    NutrientKey.WATER_G -> R.string.n_water
}
