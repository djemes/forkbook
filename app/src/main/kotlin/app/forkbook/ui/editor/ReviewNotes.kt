package app.forkbook.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.data.recipe.newRecipeId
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

/** One thing the import couldn't fill in, in the words the review screen uses (IMP-9). */
enum class ReviewGap { TITLE, SERVINGS, INGREDIENTS, STEPS, TIME }

/** The review screen's extra state: what the source gave, what's missing, and whether this is already in the Library. */
data class ReviewState(
    val jobId: String,
    val draft: RecipeDraft,
    val gaps: List<ReviewGap>,
    /** Where it came from, for the top of the page: a site or a person. */
    val sourceName: String?,
    /** A recipe that looks like this one (IMP-10), until the user says to import anyway. */
    val duplicateId: String? = null,
) {
    companion object {
        fun of(jobId: String, draft: RecipeDraft, duplicateId: String?) = ReviewState(
            jobId = jobId,
            draft = draft,
            gaps = buildList {
                if (draft.title.isNullOrBlank()) add(ReviewGap.TITLE)
                if (draft.servings == null) add(ReviewGap.SERVINGS)
                if (draft.ingredients.isEmpty()) add(ReviewGap.INGREDIENTS)
                if (draft.steps.isEmpty()) add(ReviewGap.STEPS)
                if (draft.totalMin == null && draft.prepMin == null && draft.cookMin == null) add(ReviewGap.TIME)
            },
            sourceName = draft.siteName ?: draft.author,
            duplicateId = duplicateId,
        )
    }
}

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
            prepMin = draft.prepMin,
            cookMin = draft.cookMin,
            totalMin = total,
            totalMinIsManual = draft.totalMin != null,
            cuisine = draft.cuisine,
            notes = listOfNotNull(draft.notes, draft.foundFrom?.let(foundFromLine)).joinToString("\n").ifEmpty { null },
            origin = origin(draft.platform),
            source = RecipeSource(platform = draft.platform, url = draft.sourceUrl, name = draft.siteName, author = draft.author),
            statedNutritionJson = draft.statedNutritionJson,
            ingredients = draft.ingredients.map { Ingredient(newRecipeId(), it.text, groupLabel = it.group) },
            steps = draft.steps.map { Step(newRecipeId(), it.text, it.section) },
            tags = draft.keywords.map { Tag(newRecipeId(), it) },
        )
    }

    /** What's on the form, kept for later ("Save as draft"). The source stays what the import found. */
    fun toDraft(recipe: Recipe, found: RecipeDraft): RecipeDraft = found.copy(
        title = recipe.title.ifBlank { null },
        description = recipe.description,
        coverPath = recipe.coverImagePath,
        servings = recipe.servings.takeUnless { recipe.servingsEstimated },
        yieldText = recipe.yieldText,
        prepMin = recipe.prepMin,
        cookMin = recipe.cookMin,
        totalMin = recipe.totalMin.takeIf { recipe.totalMinIsManual },
        cuisine = recipe.cuisine,
        keywords = recipe.tags.map { it.name },
        notes = recipe.notes,
        foundFrom = null,
        ingredients = recipe.ingredients.filter { it.originalText.isNotBlank() }.map { DraftIngredient(it.originalText, it.groupLabel) },
        steps = recipe.steps.filter { it.text.isNotBlank() }.map { DraftStep(it.text, it.sectionLabel) },
    )

    private fun origin(platform: SourcePlatform?): Origin = when (platform) {
        SourcePlatform.INSTAGRAM, SourcePlatform.TIKTOK, SourcePlatform.YOUTUBE -> Origin.IMPORTED_SOCIAL
        SourcePlatform.TEXT, null -> Origin.MANUAL
        else -> Origin.IMPORTED_WEB
    }
}

/** The top of the review page: where it's from, what's missing in plain sentences, and "You already have this". */
@Composable
fun ReviewNotes(review: ReviewState, onOpenDuplicate: (String) -> Unit, onImportAnyway: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().background(colors.surfaceContainerLow, RoundedCornerShape(CORNER)).padding(16.dp),
    ) {
        Text(
            review.sourceName?.let { stringResource(R.string.review_from, it) } ?: stringResource(R.string.review_from_unknown),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.semantics { heading() },
        )
        review.gaps.forEach { Text(stringResource(gapText(it)), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant) }
        review.duplicateId?.let { id ->
            Text(stringResource(R.string.review_duplicate), style = MaterialTheme.typography.bodyLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { onOpenDuplicate(id) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.review_duplicate_open)) }
                TextButton(onClick = onImportAnyway, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.review_duplicate_anyway)) }
            }
        }
    }
}

private fun gapText(gap: ReviewGap): Int = when (gap) {
    ReviewGap.TITLE -> R.string.review_gap_title
    ReviewGap.SERVINGS -> R.string.review_gap_servings
    ReviewGap.INGREDIENTS -> R.string.review_gap_ingredients
    ReviewGap.STEPS -> R.string.review_gap_steps
    ReviewGap.TIME -> R.string.review_gap_time
}

private val CORNER = 20.dp
