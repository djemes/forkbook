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
