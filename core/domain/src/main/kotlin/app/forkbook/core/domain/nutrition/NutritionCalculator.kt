package app.forkbook.core.domain.nutrition

import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.NutrientValue
import app.forkbook.core.model.Nutrients
import app.forkbook.core.model.NutritionStatus

/**
 * Recipe nutrition from its ingredients (NUT-5, NUT-6), the way Forkcast's RecipeMath adds them up:
 * nutrients = food per 100 g × grams ÷ 100, summed; per serving ÷ servings; per 100 g ÷ the dish's weight.
 * Numbers only ever come from food databases (CLAUDE.md rule 2).
 */
object NutritionCalculator {

    /** One ingredient line, resolved as far as it could be. */
    data class Line(
        /** Null when the amount couldn't be weighed. */
        val grams: Double?,
        /** The matched food's nutrients per 100 g; null when unmatched. */
        val per100g: Nutrients?,
        /** "To taste", a pinch, optional: left out on purpose and not a gap. */
        val notCounted: Boolean,
    ) {
        val isResolved: Boolean get() = !notCounted && grams != null && grams > 0 && per100g != null
    }

    data class Result(
        val total: Map<NutrientKey, NutrientValue>,
        val perServing: Map<NutrientKey, NutrientValue>,
        /** Per 100 g of the dish; unavailable when part of the weight is unknown and no cooked weight was given. */
        val per100g: Map<NutrientKey, NutrientValue>,
        val status: NutritionStatus,
        /** Lines that should count. */
        val countedLines: Int,
        /** Counted lines with no match or no weight: "1 of 10 ingredients not counted". */
        val missingLines: Int,
        /** Weight of the matched ingredients, before cooking. */
        val rawGrams: Double,
        /** The dish's weight: the cooked weight when given, else [rawGrams]. */
        val finalGrams: Double?,
        val servings: Double,
    ) {
        operator fun get(key: NutrientKey): NutrientValue = perServing[key] ?: NutrientValue.Unavailable
    }

    /**
     * @param scale how much of the recipe is being made (2.0 when servings are doubled in cooking mode); totals
     * scale, per-serving values don't.
     */
    fun calculate(lines: List<Line>, servings: Double, cookedWeightG: Double? = null, scale: Double = 1.0): Result {
        val counted = lines.filter { !it.notCounted }
        val resolved = counted.filter { it.isResolved }
        val missing = counted.size - resolved.size
        val rawGrams = resolved.sumOf { it.grams!! } * scale
        val total = NutrientKey.entries.associateWith { key -> valueFor(key, resolved, missing, scale) }
        val validServings = servings.takeIf { it > 0 && it.isFinite() }
        val perServing = total.mapValues { (_, v) -> if (validServings == null) NutrientValue.Unavailable else v.divided(validServings * scale) }
        val cooked = cookedWeightG?.takeIf { it > 0 }?.times(scale)
        val finalGrams = cooked ?: rawGrams.takeIf { it > 0 && missing == 0 }
        val per100g = total.mapValues { (_, v) -> if (finalGrams == null) NutrientValue.Unavailable else v.divided(finalGrams / 100.0) }
        val energy = total.getValue(NutrientKey.ENERGY_KCAL)
        val status = when {
            resolved.isEmpty() -> NutritionStatus.UNAVAILABLE
            missing > 0 -> NutritionStatus.PARTIAL
            energy.status == NutritionStatus.CALCULATED -> NutritionStatus.CALCULATED
            else -> NutritionStatus.PARTIAL
        }
        return Result(total, perServing, per100g, status, counted.size, missing, rawGrams, finalGrams, servings)
    }

    private fun valueFor(key: NutrientKey, resolved: List<Line>, missing: Int, scale: Double): NutrientValue {
        if (resolved.isEmpty()) return NutrientValue.Unavailable
        val having = resolved.filter { key in it.per100g!! }
        if (having.isEmpty()) return NutrientValue.Unavailable
        val amount = having.sumOf { it.per100g!!.getValue(key) * it.grams!! / 100.0 } * scale
        val weight = resolved.sumOf { it.grams!! }
        val coverage = if (weight > 0) having.sumOf { it.grams!! } / weight else 0.0
        val complete = missing == 0 && having.size == resolved.size
        return NutrientValue(amount, if (complete) NutritionStatus.CALCULATED else NutritionStatus.PARTIAL, coverage)
    }

    private fun NutrientValue.divided(by: Double): NutrientValue {
        val a = amount
        return if (a == null || by <= 0) this else copy(amount = a / by)
    }

    /** The headline nutrients; the rest show "incomplete data" below [MIN_COVERAGE] (NUT-5). */
    val HEADLINE = setOf(NutrientKey.ENERGY_KCAL, NutrientKey.PROTEIN_G, NutrientKey.CARBS_G, NutrientKey.FAT_G)
    const val MIN_COVERAGE = 0.9

    /** True when a non-headline nutrient has too little data to show a number. */
    fun isIncomplete(key: NutrientKey, value: NutrientValue): Boolean =
        key !in HEADLINE && value.status == NutritionStatus.PARTIAL && value.coverage < MIN_COVERAGE
}
