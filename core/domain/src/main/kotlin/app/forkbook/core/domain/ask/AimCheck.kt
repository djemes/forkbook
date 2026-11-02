package app.forkbook.core.domain.ask

import app.forkbook.core.model.MealTargets
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.NutrientValue
import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.RecipeAim
import kotlin.math.ceil
import kotlin.math.roundToLong

/** What a request asks a recipe to meet: its meal targets and time, as the AI receives them (DSC-6). */
val AskRequest.aim: RecipeAim get() = RecipeAim(targets, maxMinutes)

/** A meal target a recipe misses per serving, and by how much: over a limit, or under the protein target. */
data class AimMiss(val key: NutrientKey, val by: Double)

/**
 * How a calculated recipe meets the meal targets it was written for (DSC-4): what it misses, whether it surely fits,
 * and how many servings would make it fit when that alone would. Local math on calculated numbers, no AI.
 */
data class AimCheck(
    val misses: List<AimMiss>,
    /** Every target's number is calculated, so "fits" can be said when nothing is missed. */
    val sure: Boolean,
    /** "Make 5 servings": the same pot split further meets every target. Null when it wouldn't. */
    val servingsThatFit: Int?,
) {
    val fits: Boolean get() = sure && misses.isEmpty()
}

object AimChecks {
    /** More servings than this many times the recipe's own isn't a fix worth offering. */
    private const val MAX_SPLIT = 4.0
    private const val MAX_OFFERED_SERVINGS = 24
    private const val EPSILON = 1e-9

    private val LIMITS = listOf(
        NutrientKey.ENERGY_KCAL to MealTargets::kcalMax,
        NutrientKey.CARBS_G to MealTargets::carbsMaxG,
        NutrientKey.FAT_G to MealTargets::fatMaxG,
    )

    /**
     * [perServing] at [servings]. A Partial number is a lower bound, so it can show a limit is passed but never that
     * protein is reached. Null when no target has a number to check.
     */
    fun check(targets: MealTargets, perServing: Map<NutrientKey, NutrientValue>, servings: Double): AimCheck? {
        val misses = mutableListOf<AimMiss>()
        var known = 0
        var sure = true
        for ((key, limitOf) in LIMITS) {
            val limit = limitOf(targets) ?: continue
            val value = perServing[key]?.takeIf { it.amount != null && it.status.counts }
            if (value == null) {
                sure = false
                continue
            }
            known++
            if (value.status != NutritionStatus.CALCULATED) sure = false
            val amount = value.amount!!
            if (amount.roundToLong() > limit.roundToLong()) misses += AimMiss(key, amount - limit)
        }
        targets.proteinMinG?.let { min ->
            val value = perServing[NutrientKey.PROTEIN_G]?.takeIf { it.amount != null && it.status == NutritionStatus.CALCULATED }
            if (value == null) {
                sure = false
            } else {
                known++
                if (value.amount!!.roundToLong() < min.roundToLong()) misses += AimMiss(NutrientKey.PROTEIN_G, min - value.amount!!)
            }
        }
        if (known == 0) return null
        return AimCheck(misses, sure, servingsThatFit(targets, perServing, servings, misses))
    }

    /** The fewest whole servings that bring every limit within reach, with protein still met; null when none would. */
    private fun servingsThatFit(targets: MealTargets, perServing: Map<NutrientKey, NutrientValue>, servings: Double, misses: List<AimMiss>): Int? {
        if (misses.isEmpty() || misses.any { it.key == NutrientKey.PROTEIN_G } || servings <= 0) return null
        val needed = LIMITS.mapNotNull { (key, limitOf) ->
            val limit = limitOf(targets)?.takeIf { it > 0 } ?: return@mapNotNull null
            val amount = perServing[key]?.amount ?: return@mapNotNull null
            amount * servings / limit
        }.maxOrNull() ?: return null
        val n = ceil(needed - EPSILON).toInt()
        if (n <= servings || n > servings * MAX_SPLIT || n > MAX_OFFERED_SERVINGS) return null
        val protein = perServing[NutrientKey.PROTEIN_G]
        val min = targets.proteinMinG
        if (min != null && protein?.amount != null && protein.amount!! * servings / n < min) return null
        return n
    }

    private val NutritionStatus.counts: Boolean get() = this == NutritionStatus.CALCULATED || this == NutritionStatus.PARTIAL
}
