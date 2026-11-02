package app.forkbook.core.model

import kotlinx.serialization.Serializable

/**
 * What one meal should come to, per serving (DSC-6): the only numbers an AI may receive with a request (CLAUDE.md
 * rule 4). Calories in kcal, the rest in grams (rule 13). Null means no target.
 */
@Serializable
data class MealTargets(
    val kcalMax: Double? = null,
    val proteinMinG: Double? = null,
    val carbsMaxG: Double? = null,
    val fatMaxG: Double? = null,
) {
    val isEmpty: Boolean get() = kcalMax == null && proteinMinG == null && carbsMaxG == null && fatMaxG == null
}

/**
 * What a recipe an AI writes is aimed at (DSC-3, DSC-4): the request's meal targets and its time, kept with the draft
 * so review can say whether the calculated recipe meets them.
 */
@Serializable
data class RecipeAim(val targets: MealTargets = MealTargets(), val maxMinutes: Int? = null) {
    val isEmpty: Boolean get() = targets.isEmpty && maxMinutes == null
}

/**
 * Settings › Meal targets (SET-5): what Ask's words mean when they come without a number ("light", "high protein",
 * "low carb", "low fat", "quick"). Null keeps the default; a number is the user's own. kcal, grams and minutes (rule 13).
 */
@Serializable
data class MealTargetWords(
    val lightKcal: Double? = null,
    val highProteinG: Double? = null,
    val lowCarbG: Double? = null,
    val lowFatG: Double? = null,
    val quickMinutes: Int? = null,
) {
    val light: Double get() = lightKcal ?: LIGHT_KCAL
    val highProtein: Double get() = highProteinG ?: HIGH_PROTEIN_G
    val lowCarb: Double get() = lowCarbG ?: LOW_CARB_G
    val lowFat: Double get() = lowFatG ?: LOW_FAT_G
    val quick: Int get() = quickMinutes ?: QUICK_MINUTES

    companion object {
        const val LIGHT_KCAL = 500.0
        const val HIGH_PROTEIN_G = 30.0
        const val LOW_CARB_G = 30.0
        const val LOW_FAT_G = 15.0
        const val QUICK_MINUTES = 30
    }
}
