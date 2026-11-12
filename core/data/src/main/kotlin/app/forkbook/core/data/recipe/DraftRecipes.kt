package app.forkbook.core.data.recipe

import app.forkbook.core.domain.RecipeRules
import app.forkbook.core.model.DraftIngredient
import app.forkbook.core.model.DraftStep
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.Origin
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.RecipeDraft
import app.forkbook.core.model.RecipeSource
import app.forkbook.core.model.SourcePlatform
import app.forkbook.core.model.Step
import app.forkbook.core.model.Tag
import app.forkbook.core.model.TagKind

/** Between what an import found and a recipe. Provenance goes with it: the origin, the source, the source's own nutrition. */
object DraftRecipes {

    /** [foundFromLine] turns the post that led here into a line for the notes. */
    fun toRecipe(draft: RecipeDraft, foundFromLine: (String) -> String): Recipe {
        val total = RecipeRules.totalMinutes(draft.prepMin, draft.cookMin, draft.totalMin, totalIsManual = draft.totalMin != null)
        return Recipe(
            id = newRecipeId(),
            title = draft.title.orEmpty(),
            description = draft.description,
            coverImagePath = draft.coverPath,
            servings = draft.servings ?: Recipe.ESTIMATED_SERVINGS,
            servingsEstimated = draft.servings == null,
            yieldText = draft.yieldText,
            yieldAmount = draft.yieldAmount,
            yieldLabel = draft.yieldLabel,
            unitSystem = draft.unitSystem,
            prepMin = draft.prepMin,
            cookMin = draft.cookMin,
            totalMin = total,
            totalMinIsManual = draft.totalMin != null,
            cuisine = draft.cuisine,
            notes = listOfNotNull(draft.notes, draft.foundFrom?.let(foundFromLine)).joinToString("\n").ifEmpty { null },
            language = draft.language,
            parentRecipeId = draft.parentRecipeId,
            origin = draft.origin ?: if (draft.cookbookTitle != null || draft.platform?.isCookbook == true) Origin.IMPORTED_COOKBOOK else origin(draft.platform),
            source = RecipeSource(
                platform = draft.platform,
                url = draft.sourceUrl,
                name = draft.siteName,
                author = draft.author,
                cookbookTitle = draft.cookbookTitle,
                cookbookPage = draft.cookbookPage,
            ),
            videoUrl = draft.videoUrl,
            // A cookbook's recipe stays personal: it can never be shared anywhere public (LIB-7).
            personalOnly = draft.cookbookTitle != null || draft.platform?.isCookbook == true,
            statedNutritionJson = draft.statedNutritionJson,
            // The AI's food hints ride along until the line is first matched (NUT-3).
            // The parts a recipe file gave go with the line too (format 2); a line without is split when it's saved.
            ingredients = draft.ingredients.map { line ->
                val plain = Ingredient(newRecipeId(), line.text, groupLabel = line.group, aiName = line.aiName, aiQuery = line.aiQuery, aiGrams = line.aiGrams)
                line.parts?.takeIf { it.name != null }?.let(plain::withParts) ?: plain
            },
            steps = draft.steps.map { Step(newRecipeId(), it.text, it.section, it.timerSeconds) },
            tags = draft.keywords.map { Tag(newRecipeId(), it) } +
                draft.categories.filter { c -> draft.keywords.none { it.equals(c, ignoreCase = true) } }.map { Tag(newRecipeId(), it, TagKind.COURSE) },
        )
    }

    /**
     * What's on the form, kept for later ("Save as draft", or what "Correct it" corrects). The source stays what the
     * import found, and a line kept as the AI wrote it keeps its marks and food hints.
     */
    fun toDraft(recipe: Recipe, found: RecipeDraft): RecipeDraft {
        val foundLines = found.ingredients.associateBy { it.text }
        val foundSteps = found.steps.associateBy { it.text }
        return found.copy(
            title = recipe.title.ifBlank { null },
            description = recipe.description,
            coverPath = recipe.coverImagePath,
            videoUrl = recipe.videoUrl,
            servings = recipe.servings.takeUnless { recipe.servingsEstimated },
            yieldText = recipe.yieldText,
            // The parts say what the words said when found; once the words are edited, only the words stand.
            yieldAmount = recipe.yieldAmount.takeIf { recipe.yieldText == found.yieldText },
            yieldLabel = recipe.yieldLabel.takeIf { recipe.yieldText == found.yieldText },
            prepMin = recipe.prepMin,
            cookMin = recipe.cookMin,
            totalMin = recipe.totalMin.takeIf { recipe.totalMinIsManual },
            cuisine = recipe.cuisine,
            keywords = recipe.tags.filter { it.kind != TagKind.COURSE }.map { it.name },
            categories = recipe.tags.filter { it.kind == TagKind.COURSE }.map { it.name },
            notes = recipe.notes,
            foundFrom = null,
            // Parts set on the form (the editor's Details) go with the line; a line without keeps what was found.
            ingredients = recipe.ingredients.filter { it.originalText.isNotBlank() }.map {
                val line = foundLines[it.originalText]?.copy(group = it.groupLabel) ?: DraftIngredient(it.originalText, it.groupLabel)
                it.parts?.let { parts -> line.copy(parts = parts) } ?: line
            },
            steps = recipe.steps.filter { it.text.isNotBlank() }.map {
                foundSteps[it.text]?.copy(section = it.sectionLabel) ?: DraftStep(it.text, it.sectionLabel, timerSeconds = it.timerSeconds)
            },
        )
    }

    private fun origin(platform: SourcePlatform?): Origin = when (platform) {
        SourcePlatform.INSTAGRAM, SourcePlatform.TIKTOK, SourcePlatform.YOUTUBE -> Origin.IMPORTED_SOCIAL
        SourcePlatform.TEXT, null -> Origin.MANUAL
        else -> Origin.IMPORTED_WEB
    }
}
