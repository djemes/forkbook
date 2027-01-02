package app.forkbook.core.domain.plan

import app.forkbook.core.domain.taste.FoodTerm
import app.forkbook.core.domain.taste.TasteProfile
import app.forkbook.core.model.SwapReason

/** Why a meal is being swapped, if the user says; [food] is the ingredient they don't like. */
data class SwapWhy(val reason: SwapReason? = null, val food: String? = null)

/** Other recipes for a planned meal (PLAN-17), best first. The reason only changes this one list. */
object MealSwap {

    fun options(old: PlanRecipe?, recipes: List<PlanRecipe>, spot: MealSpot, profile: TasteProfile, why: SwapWhy = SwapWhy(), now: Long = 0): List<RankedRecipe> {
        val others = MealRanking(profile, now).suggest(recipes.filter { it.recipe.id != old?.recipe?.id }, spot)
        val disliked = why.food?.let(FoodTerm::typed)
        return others.sortedByDescending { it.score + bonus(it, old, why.reason) - if (disliked != null && it.has(disliked)) FAR else 0.0 }
    }

    /** What the reason asks for: a shorter recipe, or another kind of one. */
    private fun bonus(option: RankedRecipe, old: PlanRecipe?, reason: SwapReason?): Double {
        if (old == null) return 0.0
        return when (reason) {
            SwapReason.TOO_LONG -> {
                val minutes = option.recipe.totalMin
                val before = old.recipe.totalMin
                if (minutes == null || before != null && minutes >= before) -FAR else 0.0
            }
            SwapReason.NOT_IN_THE_MOOD, SwapReason.HAD_RECENTLY -> {
                val sameMain = option.of.traits.main != null && option.of.traits.main == old.traits.main
                val sameCuisine = option.of.traits.groups.cuisine == old.traits.groups.cuisine
                (if (sameMain) -ALIKE else 0.0) - if (sameCuisine) ALIKE / 2 else 0.0
            }
            SwapReason.INGREDIENT, null -> 0.0
        }
    }

    private fun RankedRecipe.has(term: FoodTerm) = of.traits.lines.any(term::isIn)

    private const val FAR = 20.0
    private const val ALIKE = 2.0
}
