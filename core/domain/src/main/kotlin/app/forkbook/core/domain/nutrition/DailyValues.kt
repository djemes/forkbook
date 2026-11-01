package app.forkbook.core.domain.nutrition

import app.forkbook.core.model.NutrientKey

/** The vitamins and minerals shown as "% Daily Value" next to their amount ("Vitamin C 45 mg · 50%", NUT-8). The FDA's values, as in Forkcast. */
object DailyValues {
    val reference: Map<NutrientKey, Double> = mapOf(
        NutrientKey.VITAMIN_A_UG to 900.0,
        NutrientKey.VITAMIN_C_MG to 90.0,
        NutrientKey.VITAMIN_D_UG to 20.0,
        NutrientKey.VITAMIN_B12_UG to 2.4,
        NutrientKey.CALCIUM_MG to 1300.0,
        NutrientKey.IRON_MG to 18.0,
        NutrientKey.MAGNESIUM_MG to 420.0,
        NutrientKey.POTASSIUM_MG to 4700.0,
        NutrientKey.SODIUM_MG to 2300.0,
    )

    /** Whole percent of the Daily Value, or null for nutrients without one here. Under 0.5 % reads 0. */
    fun percent(key: NutrientKey, amount: Double): Int? =
        reference[key]?.let { dv -> Math.round(amount / dv * PERCENT).toInt().coerceAtLeast(0) }

    private const val PERCENT = 100
}
