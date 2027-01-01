package app.forkbook.core.data.plan

import app.forkbook.core.domain.nutrition.NutritionCalculator
import app.forkbook.core.model.GramsSource
import app.forkbook.core.model.MealNumbers
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.Recipe
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * A cook's nutrients per serving as they were when it was cooked, or when its day passed (`plan_cook.nutritionJson`).
 * Keys are [NutrientKey] names, Forkcast's too. [partial] are the lower bounds among them.
 */
@Serializable
data class CookNutrition(
    val perServing: Map<String, Double> = emptyMap(),
    val partial: List<String> = emptyList(),
    /** An AI estimated the amount of an ingredient: shown with "≈". */
    val estimated: Boolean = false,
) {
    fun numbers(status: NutritionStatus?) = MealNumbers(
        kcal = perServing[NutrientKey.ENERGY_KCAL.name],
        proteinG = perServing[NutrientKey.PROTEIN_G.name],
        carbsG = perServing[NutrientKey.CARBS_G.name],
        fatG = perServing[NutrientKey.FAT_G.name],
        status = status ?: NutritionStatus.UNAVAILABLE,
        estimated = estimated,
    )

    fun encode(): String = json.encodeToString(serializer(), this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun of(recipe: Recipe, result: NutritionCalculator.Result): CookNutrition {
            val known = result.perServing.filterValues { it.amount != null }
            return CookNutrition(
                perServing = known.entries.associate { (key, value) -> key.name to value.amount!! },
                partial = known.filterValues { it.status == NutritionStatus.PARTIAL }.keys.map { it.name },
                estimated = recipe.ingredients.any { it.gramsSource == GramsSource.AI_ESTIMATE && !it.notCounted },
            )
        }

        fun decode(text: String): CookNutrition? = try {
            json.decodeFromString(serializer(), text)
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
