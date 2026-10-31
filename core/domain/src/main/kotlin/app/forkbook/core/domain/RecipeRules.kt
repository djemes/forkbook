package app.forkbook.core.domain

import app.forkbook.core.model.Origin
import app.forkbook.core.model.Recipe

/** Rules that apply whenever a recipe is saved or copied (LIB-1, LIB-2, LIB-3). */
object RecipeRules {

    /**
     * Total time shown for a recipe: the user's own value when they set one by hand,
     * otherwise prep + cook (null when neither is known).
     */
    fun totalMinutes(prepMin: Int?, cookMin: Int?, totalMin: Int?, totalIsManual: Boolean): Int? = when {
        totalIsManual -> totalMin
        prepMin == null && cookMin == null -> null
        else -> (prepMin ?: 0) + (cookMin ?: 0)
    }

    /** Applies [totalMinutes] and trims the text fields, ready to store. */
    fun normalizedForSave(recipe: Recipe, now: Long): Recipe = recipe.copy(
        title = recipe.title.trim(),
        description = recipe.description.trimToNull(),
        yieldText = recipe.yieldText.trimToNull(),
        cuisine = recipe.cuisine.trimToNull(),
        notes = recipe.notes.trimToNull(),
        totalMin = totalMinutes(recipe.prepMin, recipe.cookMin, recipe.totalMin, recipe.totalMinIsManual),
        ingredients = recipe.ingredients
            .filter { it.originalText.isNotBlank() }
            .map { it.copy(originalText = it.originalText.trim(), name = it.name.trim(), groupLabel = it.groupLabel.trimToNull()) },
        steps = recipe.steps
            .filter { it.text.isNotBlank() }
            .map { it.copy(text = it.text.trim(), sectionLabel = it.sectionLabel.trimToNull()) },
        createdAt = if (recipe.createdAt == 0L) now else recipe.createdAt,
        updatedAt = now,
    )

    /** What stops a recipe from being saved. Empty when it can be saved. */
    fun problems(recipe: Recipe): Set<SaveProblem> = buildSet {
        if (recipe.title.isBlank()) add(SaveProblem.MISSING_TITLE)
        if (!(recipe.servings > 0.0) || !recipe.servings.isFinite()) add(SaveProblem.INVALID_SERVINGS)
        if (listOfNotNull(recipe.prepMin, recipe.cookMin, recipe.totalMin).any { it < 0 }) add(SaveProblem.NEGATIVE_TIME)
    }

    /**
     * A copy of [original] with new IDs (LIB-2). The origin is kept: a duplicate of an imported recipe stays
     * imported (LIB-3). It links to the original, except an AI adaptation, which keeps the recipe it was
     * adapted from so its badge stays right. Favorite and cooking history start fresh.
     */
    fun duplicate(original: Recipe, newId: () -> String, copyTitle: (String) -> String, now: Long): Recipe = original.copy(
        id = newId(),
        title = copyTitle(original.title),
        parentRecipeId = if (original.origin == Origin.AI_ADAPTED) original.parentRecipeId else original.id,
        isFavorite = false,
        isDraft = false,
        createdAt = now,
        updatedAt = now,
        lastCookedAt = null,
        timesCooked = 0,
        ingredients = original.ingredients.map { it.copy(id = newId()) },
        steps = original.steps.map { it.copy(id = newId()) },
    )

    private fun String?.trimToNull(): String? = this?.trim()?.takeIf { it.isNotEmpty() }
}

enum class SaveProblem { MISSING_TITLE, INVALID_SERVINGS, NEGATIVE_TIME }
