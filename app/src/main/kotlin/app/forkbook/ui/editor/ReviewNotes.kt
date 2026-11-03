package app.forkbook.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.data.recipe.newRecipeId
import app.forkbook.core.domain.RecipeRules
import app.forkbook.core.domain.ask.AimCheck
import app.forkbook.core.model.AdaptPreset
import app.forkbook.core.model.DraftField
import app.forkbook.core.model.DraftIngredient
import app.forkbook.core.model.DraftStep
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.NutrientValue
import app.forkbook.core.model.Origin
import app.forkbook.core.model.RecipeAim
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.RecipeDraft
import app.forkbook.core.model.RecipeSource
import app.forkbook.core.model.SourcePlatform
import app.forkbook.core.model.Step
import app.forkbook.core.model.Tag
import app.forkbook.core.model.TagKind
import app.forkbook.ui.ask.AimLine
import app.forkbook.ui.ask.presetLabel
import app.forkbook.ui.imports.AiReviewBadge
import app.forkbook.ui.nutrition.amountText
import app.forkbook.ui.nutrition.nutrientName
import app.forkbook.ui.nutrition.nutrientText
import java.io.File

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
    /** Lines an AI added that the source didn't have, by row id, with their text as the AI wrote it: marked while unchanged. */
    val aiRows: Map<String, String> = emptyMap(),
    /** The page photos it was read from, to check it against (IMP-8): shown at the top, like Forkcast's meal photo. */
    val photos: List<File> = emptyList(),
    /** An adapted recipe's original, a serving as it is now, for "before → after" (DSC-5). Null: not adapted, or gone. */
    val before: Map<NutrientKey, NutrientValue>? = null,
) {
    companion object {
        fun of(jobId: String, draft: RecipeDraft, duplicateId: String?, base: Recipe? = null, photos: List<File> = emptyList()) = ReviewState(
            photos = photos,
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
            aiRows = base?.let { aiRows(draft, it) }.orEmpty(),
        )

        /** [base] was made from [draft] line by line, so the two lists line up. */
        private fun aiRows(draft: RecipeDraft, base: Recipe): Map<String, String> =
            draft.ingredients.zip(base.ingredients).filter { (line, _) -> line.inferred }.associate { (_, row) -> row.id to row.originalText } +
                draft.steps.zip(base.steps).filter { (line, _) -> line.inferred }.associate { (_, row) -> row.id to row.text }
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
            // A cookbook's recipe stays personal: it can never be shared anywhere public (LIB-7).
            personalOnly = draft.cookbookTitle != null || draft.platform?.isCookbook == true,
            statedNutritionJson = draft.statedNutritionJson,
            // The AI's food hints ride along until the line is first matched (NUT-3).
            ingredients = draft.ingredients.map {
                Ingredient(newRecipeId(), it.text, groupLabel = it.group, aiName = it.aiName, aiQuery = it.aiQuery, aiGrams = it.aiGrams)
            },
            steps = draft.steps.map { Step(newRecipeId(), it.text, it.section) },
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
            servings = recipe.servings.takeUnless { recipe.servingsEstimated },
            yieldText = recipe.yieldText,
            prepMin = recipe.prepMin,
            cookMin = recipe.cookMin,
            totalMin = recipe.totalMin.takeIf { recipe.totalMinIsManual },
            cuisine = recipe.cuisine,
            keywords = recipe.tags.filter { it.kind != TagKind.COURSE }.map { it.name },
            categories = recipe.tags.filter { it.kind == TagKind.COURSE }.map { it.name },
            notes = recipe.notes,
            foundFrom = null,
            ingredients = recipe.ingredients.filter { it.originalText.isNotBlank() }.map {
                foundLines[it.originalText]?.copy(group = it.groupLabel) ?: DraftIngredient(it.originalText, it.groupLabel)
            },
            steps = recipe.steps.filter { it.text.isNotBlank() }.map { foundSteps[it.text]?.copy(section = it.sectionLabel) ?: DraftStep(it.text, it.sectionLabel) },
        )
    }

    private fun origin(platform: SourcePlatform?): Origin = when (platform) {
        SourcePlatform.INSTAGRAM, SourcePlatform.TIKTOK, SourcePlatform.YOUTUBE -> Origin.IMPORTED_SOCIAL
        SourcePlatform.TEXT, null -> Origin.MANUAL
        else -> Origin.IMPORTED_WEB
    }
}

/**
 * The top of the review page: where it's from, what's missing in plain sentences, and "You already have this". When an
 * AI read it: `AI·review`, who read it, what it filled in, and what the user wrote (Forkcast's "You wrote").
 */
@Composable
@Suppress("CyclomaticComplexMethod") // One line per thing review can say, each shown only when it applies.
fun ReviewNotes(
    review: ReviewState,
    onOpenDuplicate: (String) -> Unit,
    onImportAnyway: () -> Unit,
    aim: AimActions = AimActions(),
    /** The form's nutrition a serving right now, for an adapted recipe's "before → after". */
    after: Map<NutrientKey, NutrientValue>? = null,
) {
    val colors = MaterialTheme.colorScheme
    val draft = review.draft
    val written = draft.origin == Origin.AI_GENERATED
    val adapted = draft.origin == Origin.AI_ADAPTED
    val converted = draft.origin == Origin.AI_CONVERTED
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().background(colors.surfaceContainerLow, RoundedCornerShape(CORNER)).padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                (if (written) stringResource(R.string.review_written) else null)
                    ?: (if (adapted) stringResource(R.string.review_adapted) else null)
                    ?: (if (converted) stringResource(R.string.review_converted) else null)
                    ?: cookbookSource(draft)?.let { stringResource(R.string.review_from, it) }
                    ?: review.sourceName?.let { stringResource(R.string.review_from, it) }
                    ?: stringResource(if (draft.platform == SourcePlatform.PHOTO) R.string.review_from_photos else R.string.review_from_unknown),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            if (draft.aiService != null || converted) AiReviewBadge()
        }
        draft.aiService?.let {
            val by = when {
                written -> R.string.review_written_by
                adapted -> R.string.review_adapted_by
                else -> R.string.review_read_by
            }
            Text(stringResource(by, it), style = MaterialTheme.typography.bodyMedium)
        }
        if (adapted) Adapted(draft)
        if (review.photos.isNotEmpty()) {
            Text(stringResource(R.string.review_photos_check), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
        if (draft.aiService != null && draft.aiFilled.isNotEmpty()) {
            val fields = draft.aiFilled.map { stringResource(fieldName(it)) }.joinToString(stringResource(R.string.list_separator))
            Text(stringResource(R.string.review_ai_filled, fields), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
        if (review.aiRows.isNotEmpty()) {
            Text(
                pluralStringResource(R.plurals.review_ai_lines, review.aiRows.size, review.aiRows.size),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        }
        review.gaps.forEach { Text(stringResource(gapText(it)), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant) }
        draft.userText?.takeIf { draft.aiService != null }?.let { YouWrote(it, asked = written) }
        draft.aim?.let { AimNotes(it, aim) }
        if (adapted && review.before != null && after != null) BeforeAfter(review.before, after)
        if (draft.changes.isNotEmpty()) Changes(draft.changes)
        review.duplicateId?.let { id ->
            Text(stringResource(R.string.review_duplicate), style = MaterialTheme.typography.bodyLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { onOpenDuplicate(id) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.review_duplicate_open)) }
                TextButton(onClick = onImportAnyway, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.review_duplicate_anyway)) }
            }
        }
    }
}

/** What the user pasted, for reference: three lines, the rest a tap away. */
@Composable
private fun YouWrote(text: String, asked: Boolean) {
    var open by rememberSaveable { mutableStateOf(false) }
    Text(
        stringResource(if (asked) R.string.review_you_asked else R.string.review_you_wrote, text.trim()),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = if (open) Int.MAX_VALUE else YOU_WROTE_LINES,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.heightIn(min = 48.dp).clickable(onClickLabel = stringResource(if (open) R.string.details_hide else R.string.details_show)) { open = !open },
    )
}

/** What review can do about a written recipe's meal targets (DSC-4). [check] is null until its nutrition is worked out. */
data class AimActions(
    val check: AimCheck? = null,
    val onMakeServings: (Int) -> Unit = {},
    val onFit: () -> Unit = {},
)

/**
 * What it was written for, and how the calculated recipe meets it, in neutral words ("170 kcal over this meal's target",
 * planning/DESIGN.md §16). When it misses: the same pot in more servings (local), or "Make it fit" (one AI call).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AimNotes(target: RecipeAim, actions: AimActions) {
    val colors = MaterialTheme.colorScheme
    AimLine(target, color = colors.onSurface)
    val check = actions.check ?: return
    if (check.fits) Text(stringResource(R.string.review_aim_fits), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
    check.misses.forEach { miss ->
        val amount = amountText(miss.key, miss.by)
        val words = when (miss.key) {
            NutrientKey.PROTEIN_G -> stringResource(R.string.review_under_protein, amount)
            NutrientKey.CARBS_G -> stringResource(R.string.review_over_carbs, amount)
            NutrientKey.FAT_G -> stringResource(R.string.review_over_fat, amount)
            else -> stringResource(R.string.review_over_kcal, amount)
        }
        Text(words, style = MaterialTheme.typography.bodyMedium)
    }
    if (check.misses.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            check.servingsThatFit?.let { n ->
                OutlinedButton(onClick = { actions.onMakeServings(n) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(pluralStringResource(R.plurals.review_make_servings, n, n))
                }
            }
            Button(onClick = actions.onFit, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.review_make_fit)) }
        }
    }
}

/** Where an adapted recipe came from and what it was asked for: "From your recipe “Lasagna”…", "You asked for: Lighter". */
@Composable
private fun Adapted(draft: RecipeDraft) {
    val colors = MaterialTheme.colorScheme
    draft.parentTitle?.let { Text(stringResource(R.string.review_adapted_from, it), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant) }
    val goal = draft.adaptGoal ?: return
    if (goal.preset == AdaptPreset.OWN_WORDS) {
        goal.words?.let { YouWrote(it, asked = true) }
        return
    }
    Text(stringResource(R.string.review_asked_goal, stringResource(presetLabel(goal.preset))), style = MaterialTheme.typography.bodyMedium)
    goal.words?.takeIf { goal.preset == AdaptPreset.USE_WHAT_I_HAVE }?.let {
        Text(stringResource(R.string.review_you_have, it), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
}

/** The four numbers a serving, the original's and this one's, in the budget sheet's rows (Forkcast's `TodayBudgetSheet.kt`). */
@Composable
private fun BeforeAfter(before: Map<NutrientKey, NutrientValue>, after: Map<NutrientKey, NutrientValue>) {
    Text(
        stringResource(R.string.review_per_serving),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp).semantics { heading() },
    )
    Column {
        for (key in BEFORE_AFTER) {
            val name = nutrientName(key)
            val was = nutrientText(key, before[key] ?: NutrientValue.Unavailable, short = true)
            val now = nutrientText(key, after[key] ?: NutrientValue.Unavailable, short = true)
            val spoken = stringResource(R.string.review_before_after_spoken, name, was, now)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().heightIn(min = 28.dp).clearAndSetSemantics { contentDescription = spoken },
            ) {
                Text(name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(end = 8.dp))
                Text(stringResource(R.string.review_before_after, was, now), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

private val BEFORE_AFTER = listOf(NutrientKey.ENERGY_KCAL, NutrientKey.PROTEIN_G, NutrientKey.CARBS_G, NutrientKey.FAT_G)

/** "What changed" after "Make it fit" or Adapt: the AI's own list, one line each. */
@Composable
private fun Changes(changes: List<String>) {
    Text(stringResource(R.string.review_changes), style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
    changes.forEach { Text(BULLET + it, style = MaterialTheme.typography.bodyMedium) }
}

private const val BULLET = "• "

private fun fieldName(field: DraftField): Int = when (field) {
    DraftField.TITLE -> R.string.review_field_title
    DraftField.SERVINGS -> R.string.review_field_servings
    DraftField.TIME -> R.string.review_field_time
    DraftField.DESCRIPTION -> R.string.review_field_description
}

private fun gapText(gap: ReviewGap): Int = when (gap) {
    ReviewGap.TITLE -> R.string.review_gap_title
    ReviewGap.SERVINGS -> R.string.review_gap_servings
    ReviewGap.INGREDIENTS -> R.string.review_gap_ingredients
    ReviewGap.STEPS -> R.string.review_gap_steps
    ReviewGap.TIME -> R.string.review_gap_time
}

private const val YOU_WROTE_LINES = 3
private val CORNER = 20.dp

/** "The Weeknight Kitchen, page 12", as the recipe page names a cookbook source. */
@Composable
private fun cookbookSource(draft: RecipeDraft): String? = draft.cookbookTitle?.let { app.forkbook.ui.recipe.cookbookSource(it, draft.cookbookPage) }
