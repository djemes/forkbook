package app.forkbook.core.data.nutrition

import app.forkbook.core.data.ai.AiRun
import app.forkbook.core.data.ai.AiTasks
import app.forkbook.core.data.recipe.RecipeRepository
import app.forkbook.core.model.AiProfile
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.MatchStatus
import app.forkbook.core.network.ai.AiError
import app.forkbook.core.network.ai.NormalizeIngredientsTask
import javax.inject.Inject
import javax.inject.Singleton

sealed interface AiMatchResult {
    /** [counted] of the [asked] lines count now. The others still need the user. */
    data class Done(val counted: Int, val asked: Int) : AiMatchResult

    /** No AI can answer: [off] means AI help was turned off on purpose. Nothing was sent. */
    data class NotReady(val off: Boolean) : AiMatchResult

    /** [profile]'s service may not receive recipes yet. Nothing was sent. */
    data class NeedsConsent(val profile: AiProfile) : AiMatchResult

    /** No service answered; [service] is the one [error] came from. */
    data class Failed(val error: AiError?, val service: String?) : AiMatchResult
}

/**
 * "Let AI match the rest" (NUT-9) on a saved recipe: the same hint an import asks for ([NormalizeIngredientsTask]), for
 * the lines that aren't counted yet. The AI gives a name to look up and an amount, marked "≈ estimate"; the numbers come
 * from the food database as always (CLAUDE.md rule 2). Only those lines are sent, in one request (rules 3 and 4), and
 * nothing that already counts is touched.
 */
@Singleton
class AiIngredientMatcher @Inject constructor(private val ai: AiTasks, private val recipes: RecipeRepository) {

    suspend fun match(recipeId: String): AiMatchResult {
        val asked = recipes.get(recipeId)?.ingredients.orEmpty().filter { it.needsMatch }
        if (asked.isEmpty()) return AiMatchResult.Done(0, 0)
        return when (val run = ai.run(NormalizeIngredientsTask, asked.map { it.originalText })) {
            is AiRun.Answered -> {
                val hints = run.value.mapNotNull { hint -> asked.getOrNull(hint.index)?.let { it.id to hint } }.toMap()
                // Read again: the answer took a while, and a line changed or fixed meanwhile keeps what the user did.
                val recipe = recipes.get(recipeId) ?: return AiMatchResult.Done(0, asked.size)
                val textAsked = asked.associate { it.id to it.originalText }
                val hinted = recipe.ingredients.map { line ->
                    val hint = hints[line.id]?.takeIf { line.needsMatch && textAsked[line.id] == line.originalText } ?: return@map line
                    line.copy(aiName = hint.name, aiQuery = hint.query, aiGrams = hint.grams)
                }
                val saved = if (hinted == recipe.ingredients) recipe else recipes.save(recipe.copy(ingredients = hinted))
                AiMatchResult.Done(saved.ingredients.count { it.id in textAsked && !it.needsMatch }, asked.size)
            }
            AiRun.Off -> AiMatchResult.NotReady(off = true)
            AiRun.NotSetUp -> AiMatchResult.NotReady(off = false)
            is AiRun.NeedsConsent -> AiMatchResult.NeedsConsent(run.profile)
            is AiRun.Failed -> {
                val error = run.outcome.finalError
                AiMatchResult.Failed(error, run.outcome.attempts.lastOrNull { it.error === error }?.profile?.name)
            }
        }
    }
}

/** A line that should count and doesn't: no food, or no weight. The same lines "… not counted" names. */
private val Ingredient.needsMatch: Boolean
    get() = !notCounted && matchStatus != MatchStatus.NOT_COUNTED && (foodId == null || grams == null)
