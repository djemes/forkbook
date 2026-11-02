package app.forkbook.core.domain.ask

import app.forkbook.core.domain.ingredient.IngredientNames
import app.forkbook.core.model.MealTargets
import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.Origin
import app.forkbook.core.model.RecipeSummary
import kotlin.math.floor

/** How a recipe meets a request's meal targets (DSC-2). */
sealed interface AskFit {
    /** As it is. */
    data object Whole : AskFit

    /** At a smaller serving, ½ or ¾: "Fits at ¾ serving". */
    data class Portion(val portion: Double) : AskFit

    /** Its AI-adapted version fits as it is: "Fits with the lighter version". */
    data class Lighter(val recipeId: String) : AskFit
}

/** The Library's answer to a request: the recipes in order, how each fits, and where the partial matches start. */
data class AskResults(
    val request: AskRequest,
    val recipes: List<RecipeSummary>,
    val fits: Map<String, AskFit>,
    /** Recipes before this index match every word of the request; the rest match some. */
    val fullMatches: Int,
)

/**
 * Orders the Library for a request with local math only (DSC-2, CLAUDE.md rule 3): recipes matching more of the
 * request first, then, with a protein target, more protein first, then whole servings before smaller ones.
 */
object AskRanking {
    private const val SMALLEST_PORTION = 0.5
    private const val PORTION_STEPS = 4.0

    /** How [recipe] meets [targets], or null when it doesn't. Only calculated calories can be under a limit (LIB-5). */
    fun fit(recipe: RecipeSummary, targets: MealTargets, adapted: List<RecipeSummary> = emptyList()): AskFit? {
        own(recipe, targets)?.let { return it }
        val lighter = adapted.firstOrNull { it.parentRecipeId == recipe.id && it.origin == Origin.AI_ADAPTED && own(it, targets) == AskFit.Whole }
        return lighter?.let { AskFit.Lighter(it.id) }
    }

    private fun own(recipe: RecipeSummary, targets: MealTargets): AskFit? {
        var portion = 1.0
        targets.kcalMax?.let { max ->
            val kcal = recipe.kcalPerServing?.takeIf { recipe.nutritionStatus == NutritionStatus.CALCULATED } ?: return null
            if (kcal > max) {
                portion = floor(max / kcal * PORTION_STEPS) / PORTION_STEPS
                if (portion < SMALLEST_PORTION) return null
            }
        }
        targets.proteinMinG?.let { min ->
            val known = recipe.nutritionStatus == NutritionStatus.CALCULATED || recipe.nutritionStatus == NutritionStatus.PARTIAL
            val protein = recipe.proteinGPerServing?.takeIf { known } ?: return null
            if (protein * portion < min) return null
        }
        return if (portion < 1.0) AskFit.Portion(portion) else AskFit.Whole
    }

    /**
     * [candidates] are the Library's recipes after its filters, in the user's sort. [hits] holds, for each of the
     * request's terms in order, the recipes that mention it; [excluded] the ones a "without" leaves out. [similarity]
     * is set for "similar to …": only those recipes, most alike first.
     */
    @Suppress("LongParameterList") // What one ranking needs, each from its own query.
    fun rank(
        request: AskRequest,
        candidates: List<RecipeSummary>,
        hits: List<Set<String>>,
        excluded: Set<String> = emptySet(),
        adapted: List<RecipeSummary> = emptyList(),
        similarity: Map<String, Double>? = null,
    ): AskResults {
        val must = request.terms.indices.filterNot { request.terms[it].soft }
        val soft = request.terms.indices.filter { request.terms[it].soft }
        val withTargets = request.targets.kcalMax != null || request.targets.proteinMinG != null
        val entries = candidates.mapIndexedNotNull { index, recipe ->
            if (recipe.id in excluded) return@mapIndexedNotNull null
            val matched = must.count { recipe.id in hits.getOrElse(it) { emptySet() } }
            if (must.isNotEmpty() && matched == 0) return@mapIndexedNotNull null
            val alike = similarity?.let { it[recipe.id] ?: return@mapIndexedNotNull null } ?: 0.0
            val fit = if (withTargets) fit(recipe, request.targets, adapted) ?: return@mapIndexedNotNull null else AskFit.Whole
            Entry(recipe, index, matched, soft.count { recipe.id in hits.getOrElse(it) { emptySet() } }, alike, fit)
        }
        val proteinFirst = request.targets.proteinMinG != null
        val sorted = entries.sortedWith(
            compareByDescending<Entry> { it.matched }
                .thenByDescending { it.alike }
                .thenByDescending { if (proteinFirst) it.protein else 0.0 }
                .thenByDescending { it.portion }
                .thenByDescending { it.soft }
                .thenBy { it.index },
        )
        val full = if (must.size < 2) sorted.size else sorted.count { it.matched == must.size }
        return AskResults(request, sorted.map { it.recipe }, sorted.filter { it.fit != AskFit.Whole }.associate { it.recipe.id to it.fit }, full)
    }

    /**
     * How alike two recipes are, from their ingredients' words (Jaccard), with a little more for the same cuisine.
     * Everyday pantry words don't count.
     */
    fun similarity(a: Set<String>, b: Set<String>, sameCuisine: Boolean): Double {
        val x = a - PANTRY
        val y = b - PANTRY
        val union = (x union y).size
        val shared = if (union == 0) 0.0 else (x intersect y).size.toDouble() / union
        return shared + if (sameCuisine) CUISINE_BONUS else 0.0
    }

    /** An ingredient list's words, folded, for [similarity]. */
    fun ingredientWords(names: List<String>): Set<String> =
        names.flatMap { IngredientNames.searchWords(it) }.mapTo(HashSet()) { AskWords.fold(it) }

    /** Below this, a recipe isn't shown as similar. */
    const val SIMILAR_ENOUGH = 0.2
    private const val CUISINE_BONUS = 0.15
    private val PANTRY = setOf("salt", "pepper", "water", "oil", "sugar", "sal", "pimenta", "agua", "azeite", "oleo", "acucar")

    private class Entry(val recipe: RecipeSummary, val index: Int, val matched: Int, val soft: Int, val alike: Double, val fit: AskFit) {
        val portion: Double get() = (fit as? AskFit.Portion)?.portion ?: 1.0
        val protein: Double get() = (recipe.proteinGPerServing ?: 0.0) * portion
    }
}
