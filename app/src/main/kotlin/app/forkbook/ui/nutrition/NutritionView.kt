package app.forkbook.ui.nutrition

import app.forkbook.core.domain.nutrition.NutritionCalculator
import app.forkbook.core.model.Food
import app.forkbook.core.model.FoodSource
import app.forkbook.core.model.GramsSource
import app.forkbook.core.model.MatchStatus
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.NutrientValue
import app.forkbook.core.model.Recipe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/** What the nutrition panel shows: per serving, for the whole recipe, or per 100 g (NUT-6). */
enum class NutritionBasis { SERVING, RECIPE, PER_100G }

/** Where one ingredient line stands. */
enum class LineState { MATCHED, NEEDS_FOOD, NEEDS_AMOUNT, NOT_COUNTED }

data class LineNutrition(
    val state: LineState,
    val foodName: String? = null,
    val source: FoodSource? = null,
    val grams: Double? = null,
    val gramsSource: GramsSource? = null,
)

/** A recipe's calculated nutrition with what the UI needs around it. */
data class NutritionView(
    val result: NutritionCalculator.Result,
    val lines: Map<String, LineNutrition>,
    /** The first line that keeps the recipe partial, for "Fix". */
    val firstMissing: String?,
    /** The source's own numbers per serving (NUT-5 "Stated by source"), never mixed with [result]. */
    val stated: Map<NutrientKey, Double>,
) {
    fun values(basis: NutritionBasis): Map<NutrientKey, NutrientValue> = when (basis) {
        NutritionBasis.SERVING -> result.perServing
        NutritionBasis.RECIPE -> result.total
        NutritionBasis.PER_100G -> result.per100g
    }

    companion object {
        /** [scale] is how much of the recipe is shown (Phase 4.6): each line's weight follows it, as the line's text does. */
        fun build(recipe: Recipe, foods: Map<String, Food>, result: NutritionCalculator.Result, scale: Double = 1.0): NutritionView {
            val lines = recipe.ingredients.associate { ing ->
                val food = ing.foodId?.let { foods[it] }
                val state = when {
                    ing.notCounted || ing.matchStatus == MatchStatus.NOT_COUNTED -> LineState.NOT_COUNTED
                    food == null -> LineState.NEEDS_FOOD
                    ing.grams == null -> LineState.NEEDS_AMOUNT
                    else -> LineState.MATCHED
                }
                ing.id to LineNutrition(state, food?.name, food?.source, ing.grams?.times(scale), ing.gramsSource)
            }
            val missing = recipe.ingredients.firstOrNull { lines[it.id]?.state in setOf(LineState.NEEDS_FOOD, LineState.NEEDS_AMOUNT) }?.id
            return NutritionView(result, lines, missing, stated(recipe.statedNutritionJson))
        }

        /**
         * The source's numbers: a JSON object of `NutrientKey` names to amounts per serving, e.g.
         * `{"ENERGY_KCAL": 548, "PROTEIN_G": 42.1}`. Anything else is ignored.
         */
        fun stated(json: String?): Map<NutrientKey, Double> {
            if (json.isNullOrBlank()) return emptyMap()
            val obj = runCatching { Json.parseToJsonElement(json) as? JsonObject }.getOrNull() ?: return emptyMap()
            return obj.mapNotNull { (k, v) ->
                val key = NutrientKey.entries.firstOrNull { it.name == k }
                val amount = (v as? JsonPrimitive)?.doubleOrNull
                if (key != null && amount != null && amount >= 0) key to amount else null
            }.toMap()
        }
    }
}
