package app.forkbook.core.model

/**
 * What one meal should come to, per serving (DSC-6): the only numbers an AI may receive with a request (CLAUDE.md
 * rule 4). Calories in kcal, the rest in grams (rule 13). Null means no target.
 */
data class MealTargets(
    val kcalMax: Double? = null,
    val proteinMinG: Double? = null,
    val carbsMaxG: Double? = null,
    val fatMaxG: Double? = null,
) {
    val isEmpty: Boolean get() = kcalMax == null && proteinMinG == null && carbsMaxG == null && fatMaxG == null
}
