package app.forkbook.core.domain.plan

import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.Rating
import app.forkbook.core.model.RecipeSummary

/** Which recipes fit a meal (PLAN-4), for the picker. */
object PlanFit {

    /** [fits] first, then the ones only short of protein; each loved first and "Not again" last, otherwise in the order they came. */
    data class Choices(val fits: List<RecipeSummary> = emptyList(), val others: List<RecipeSummary> = emptyList()) {
        val isEmpty: Boolean get() = fits.isEmpty() && others.isEmpty()
    }

    /** [last] are recipes the user's diet style or "Never use" foods speak against: still there to pick, after everything else. */
    fun choices(recipes: List<RecipeSummary>, room: MealRoom, last: Set<String> = emptySet()): Choices {
        val (fits, others) = recipes.partition { it.id !in last && fits(it, room) }
        return Choices(fits.sortedBy(::rank), others.sortedWith(compareBy({ it.id in last }, { !fits(it, room.copy(proteinMinG = null)) }, ::rank)))
    }

    /**
     * One serving against the meal's room. A partly counted recipe's numbers are lower bounds, so it can't be known to
     * stay under a maximum. With no budget nothing "fits": there's nothing to fit.
     */
    fun fits(recipe: RecipeSummary, room: MealRoom): Boolean {
        if (room.kcalMax == null && room.proteinMinG == null) return false
        val exact = recipe.nutritionStatus == NutritionStatus.CALCULATED || recipe.nutritionStatus == NutritionStatus.STATED_BY_SOURCE
        val kcal = recipe.kcalPerServing
        val protein = recipe.proteinGPerServing
        return (room.kcalMax == null || exact && kcal != null && kcal <= room.kcalMax) &&
            (room.proteinMinG == null || protein != null && protein >= room.proteinMinG)
    }

    private fun rank(recipe: RecipeSummary): Int = when (recipe.rating) {
        Rating.LOVED -> 0
        Rating.LIKED -> 1
        null -> 2
        Rating.NOT_AGAIN -> 3
    }
}
