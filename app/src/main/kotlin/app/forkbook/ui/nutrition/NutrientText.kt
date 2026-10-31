package app.forkbook.ui.nutrition

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.forkbook.R
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.NutrientUnit
import java.text.NumberFormat
import java.util.Locale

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
