package app.forkbook.core.domain

import app.forkbook.core.model.Origin
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.SourcePlatform

/** Rules that apply whenever a recipe is saved, copied or shared (LIB-1, LIB-2, LIB-3, IMP-14). */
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
     * adapted from so its badge stays right. Favorite, pin, rating and cooking history start fresh.
     */
    fun duplicate(original: Recipe, newId: () -> String, copyTitle: (String) -> String, now: Long): Recipe = original.copy(
        id = newId(),
        title = copyTitle(original.title),
        parentRecipeId = if (original.origin == Origin.AI_ADAPTED) original.parentRecipeId else original.id,
        isFavorite = false,
        pinOrder = null,
        isDraft = false,
        createdAt = now,
        updatedAt = now,
        lastCookedAt = null,
        timesCooked = 0,
        rating = null,
        ingredients = original.ingredients.map { it.copy(id = newId()) },
        steps = original.steps.map { it.copy(id = newId()) },
    )

    /**
     * [recipe] as it goes into a recipe file (IMP-14): the recipe itself, and nothing about how it's used on this phone.
     * Favorite, pin, rating, cooking history and saved servings stay here, the link to an original that isn't in the file goes, and
     * the notes go along only when the user asks.
     */
    fun forSharing(recipe: Recipe, includeNotes: Boolean): Recipe = recipe.copy(
        notes = recipe.notes.takeIf { includeNotes },
        parentRecipeId = null,
        isFavorite = false,
        pinOrder = null,
        isDraft = false,
        preferredServings = null,
        lastCookedAt = null,
        timesCooked = 0,
        rating = null,
    )

    /**
     * A recipe from someone's file, as it joins this Library (IMP-14): new IDs for it and every row, so nothing here is
     * ever overwritten, and a fresh history. Their own recipe becomes "Shared with you"; one they imported keeps its
     * origin and source, so a cookbook's recipe stays personal (LIB-7) and an AI's stays labeled (rule 14).
     */
    fun received(recipe: Recipe, newId: () -> String, now: Long): Recipe {
        val theirOwn = recipe.origin == Origin.MANUAL || recipe.origin == Origin.SHARED
        return recipe.copy(
            id = newId(),
            origin = if (theirOwn) Origin.SHARED else recipe.origin,
            source = if (theirOwn) recipe.source.copy(platform = SourcePlatform.FILE) else recipe.source,
            parentRecipeId = null,
            isFavorite = false,
            pinOrder = null,
            isDraft = false,
            createdAt = now,
            updatedAt = now,
            lastCookedAt = null,
            timesCooked = 0,
            rating = null,
            preferredServings = null,
            ingredients = recipe.ingredients.map { it.copy(id = newId()) },
            steps = recipe.steps.map { it.copy(id = newId()) },
            tags = recipe.tags.map { it.copy(id = newId()) },
        )
    }

    private fun String?.trimToNull(): String? = this?.trim()?.takeIf { it.isNotEmpty() }
}

enum class SaveProblem { MISSING_TITLE, INVALID_SERVINGS, NEGATIVE_TIME }
