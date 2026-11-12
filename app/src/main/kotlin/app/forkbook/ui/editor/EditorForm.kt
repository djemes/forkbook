package app.forkbook.ui.editor

import app.forkbook.core.domain.EditorRow
import app.forkbook.core.domain.GroupedRows
import app.forkbook.core.domain.RecipeRules
import app.forkbook.core.domain.ingredient.IngredientSplitter
import app.forkbook.core.domain.ingredient.PastedIngredients
import app.forkbook.core.importer.VideoCheck
import app.forkbook.core.importer.VideoLinks
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.IngredientParts
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.Step
import app.forkbook.core.model.Tag
import app.forkbook.core.model.TagKind
import app.forkbook.ui.format.Formats
import java.util.Locale

/**
 * An ingredient line being edited. [source] keeps the parsed fields of a line the user hasn't changed. [parts]: the
 * line's parts as the user set them in Details (Phase 8.17b); null while they're the line's own, which follow its text.
 */
data class IngredientDraft(val id: String, val text: String, val source: Ingredient? = null, val parts: PartsForm? = null) {
    /** The parts the line has without the user's Details: its source's while its text is the same, else the rules'. */
    val lineParts: IngredientParts
        get() = source?.takeIf { it.originalText == text }?.parts ?: IngredientSplitter.split(text).toParts()
}

/** A step being edited. [timerSeconds] is the timer its source gave it (format 2), kept while the step's words are. */
data class StepDraft(val id: String, val text: String, val timerSeconds: Int? = null, val timerFor: String? = null)

enum class FormError { TITLE_MISSING, SERVINGS_INVALID, PREP_INVALID, COOK_INVALID, TOTAL_INVALID, COOKED_WEIGHT_INVALID, VIDEO_INVALID, PARTS_INVALID }

/**
 * Everything the editor shows, as the user typed it. Numbers stay text until [toRecipe], so a half-typed
 * "1," is never lost. Pure, apart from the locale it reads numbers in.
 */
data class EditorForm(
    val title: String = "",
    val description: String = "",
    val servings: String = "",
    val yieldText: String = "",
    val prep: String = "",
    val cook: String = "",
    /** Empty means "prep + cook". Typing a value sets the total by hand. */
    val total: String = "",
    val cuisine: String = "",
    /** Comma-separated. */
    val tags: String = "",
    val notes: String = "",
    val coverPath: String? = null,
    /** "Video link" (Phase 8.15), as typed. Saved in YouTube's or Vimeo's own form; blank is no video. */
    val video: String = "",
    /** Grams of the finished dish, for per-100 g values (NUT-6). Empty means the ingredients' weight. */
    val cookedWeight: String = "",
    val ingredients: List<EditorRow<IngredientDraft>> = emptyList(),
    val steps: List<EditorRow<StepDraft>> = emptyList(),
) {
    fun errors(locale: Locale): Set<FormError> = buildSet {
        if (title.isBlank()) add(FormError.TITLE_MISSING)
        val servingsValue = Formats.parseNumber(servings, locale)
        if (servings.isNotBlank() && (servingsValue == null || servingsValue <= 0.0)) add(FormError.SERVINGS_INVALID)
        if (!validMinutes(prep)) add(FormError.PREP_INVALID)
        if (!validMinutes(cook)) add(FormError.COOK_INVALID)
        if (!validMinutes(total)) add(FormError.TOTAL_INVALID)
        val cooked = Formats.parseNumber(cookedWeight, locale)
        if (cookedWeight.isNotBlank() && (cooked == null || cooked <= 0.0)) add(FormError.COOKED_WEIGHT_INVALID)
        if (VideoLinks.check(video) == VideoCheck.Invalid) add(FormError.VIDEO_INVALID)
        if (partsErrors().isNotEmpty()) add(FormError.PARTS_INVALID)
    }

    /** Keys of the ingredient rows whose Details have a number that isn't one. */
    fun partsErrors(): Set<String> = ingredients.filterIsInstance<EditorRow.Item<IngredientDraft>>()
        .filter { it.value.parts?.errors()?.isNotEmpty() == true }
        .mapTo(HashSet()) { it.key }

    /** The total shown as a hint while the user hasn't set one: prep + cook. */
    fun computedTotal(): Int? = RecipeRules.totalMinutes(Formats.parseMinutes(prep), Formats.parseMinutes(cook), null, totalIsManual = false)

    /** The recipe to save, built on [base] so fields the editor doesn't show (origin, source, history) are kept. */
    fun toRecipe(base: Recipe, locale: Locale, newId: () -> String): Recipe {
        val existingTags = base.tags.filter { it.kind == TagKind.TAG }.associateBy { it.name.lowercase() }
        val editedTags = tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
            .map { name -> existingTags[name.lowercase()] ?: Tag(newId(), name, TagKind.TAG) }
        return base.copy(
            title = title,
            description = description.ifBlank { null },
            servings = Formats.parseNumber(servings, locale) ?: DEFAULT_SERVINGS,
            // Left blank, it's a guess; typing a number is the only thing that clears the mark (owner, 2026-11-01).
            servingsEstimated = Formats.parseNumber(servings, locale) == null,
            yieldText = yieldText.ifBlank { null },
            // The yield in parts says what the words said; once the words change, only the words stand.
            yieldAmount = base.yieldAmount.takeIf { yieldText == base.yieldText.orEmpty() },
            yieldLabel = base.yieldLabel.takeIf { yieldText == base.yieldText.orEmpty() },
            prepMin = Formats.parseMinutes(prep),
            cookMin = Formats.parseMinutes(cook),
            totalMin = Formats.parseMinutes(total),
            totalMinIsManual = total.isNotBlank(),
            cuisine = cuisine.ifBlank { null },
            notes = notes.ifBlank { null },
            coverImagePath = coverPath,
            videoUrl = VideoLinks.normalize(video),
            cookedWeightG = Formats.parseNumber(cookedWeight, locale)?.takeIf { it > 0 },
            // Categories, courses and diets aren't edited here yet: keep them.
            tags = base.tags.filter { it.kind != TagKind.TAG } + editedTags,
            ingredients = GroupedRows.fromRows(ingredients) { draft, label ->
                val unchanged = draft.source?.takeIf { it.originalText == draft.text }
                val line = unchanged?.copy(groupLabel = label) ?: Ingredient(draft.id, draft.text, groupLabel = label)
                // Parts set in Details are the line's own; untouched, a line keeps its source's or is split when saved.
                draft.parts?.let { line.withParts(it.toParts(draft.text)) } ?: line
            },
            steps = GroupedRows.fromRows(steps) { draft, label -> Step(draft.id, draft.text, label, draft.timerSeconds.takeIf { draft.timerFor == draft.text }) },
        )
    }

    // ---- Ingredient and step rows. Keys say which list a row is in, so rows never cross between lists.

    fun addIngredient(id: String) = copy(ingredients = ingredients + EditorRow.Item(INGREDIENT_PREFIX + id, IngredientDraft(id, "")))

    fun addIngredientGroup(id: String) = copy(ingredients = ingredients + EditorRow.Header(INGREDIENT_HEADER_PREFIX + id, ""))

    fun addStep(id: String) = copy(steps = steps + EditorRow.Item(STEP_PREFIX + id, StepDraft(id, "")))

    fun addStepSection(id: String) = copy(steps = steps + EditorRow.Header(STEP_HEADER_PREFIX + id, ""))

    /** New text for an ingredient, a step, or a group or section heading. */
    fun setRowText(key: String, text: String) = copy(
        ingredients = ingredients.map { if (it.key == key) it.withText(text) { d -> d.copy(text = text) } else it },
        steps = steps.map { if (it.key == key) it.withText(text) { d -> d.copy(text = text) } else it },
    )

    /** The Details of an ingredient row: the user's, or the line's own as a form. Null for a key that isn't one. */
    fun partsOf(key: String, locale: Locale): PartsForm? {
        val draft = (ingredients.firstOrNull { it.key == key } as? EditorRow.Item)?.value ?: return null
        return draft.parts ?: PartsForm.of(draft.lineParts, locale)
    }

    /** Details changed ([parts]), or put back to the line's own (null). */
    fun setParts(key: String, parts: PartsForm?) = copy(
        ingredients = ingredients.map { row -> if (row.key == key && row is EditorRow.Item) row.copy(value = row.value.copy(parts = parts)) else row },
    )

    /**
     * "Paste ingredients" (Phase 8.17b): the ticked lines after the list, headings as groups. Empty lines go first, so a
     * new recipe's blank line doesn't stay above them.
     */
    fun addPasted(lines: List<PastedIngredients.Line>, newId: () -> String): EditorForm {
        val kept = ingredients.filterNot { it is EditorRow.Item && it.value.text.isBlank() && it.value.parts == null }
        val added = lines.map { line ->
            val id = newId()
            if (line.heading) EditorRow.Header(INGREDIENT_HEADER_PREFIX + id, line.text) else EditorRow.Item(INGREDIENT_PREFIX + id, IngredientDraft(id, line.text))
        }
        return copy(ingredients = kept + added)
    }

    fun removeRow(key: String) = copy(ingredients = ingredients.filterNot { it.key == key }, steps = steps.filterNot { it.key == key })

    /** Drag and drop: [from] takes [to]'s place, when both are in the same list. */
    fun move(from: String, to: String) = when {
        ingredients.any { it.key == from } && ingredients.any { it.key == to } -> copy(ingredients = ingredients.moved(from, to))
        steps.any { it.key == from } && steps.any { it.key == to } -> copy(steps = steps.moved(from, to))
        else -> this
    }

    /** One place up (-1) or down (+1) within its list, for accessibility actions. */
    fun moveBy(key: String, delta: Int): EditorForm {
        fun <T> List<EditorRow<T>>.shift(): List<EditorRow<T>> {
            val i = indexOfFirst { it.key == key }
            val j = i + delta
            return if (i < 0 || j !in indices) this else moved(key, this[j].key)
        }
        return copy(ingredients = ingredients.shift(), steps = steps.shift())
    }

    companion object {
        const val DEFAULT_SERVINGS = Recipe.ESTIMATED_SERVINGS
        const val INGREDIENT_PREFIX = "ing:"
        const val STEP_PREFIX = "step:"
        const val INGREDIENT_HEADER_PREFIX = "ing-group:"
        const val STEP_HEADER_PREFIX = "step-section:"

        fun from(recipe: Recipe, locale: Locale, newId: () -> String) = EditorForm(
            title = recipe.title,
            description = recipe.description.orEmpty(),
            servings = if (recipe.servingsEstimated) "" else Formats.number(recipe.servings, locale),
            yieldText = recipe.yieldText.orEmpty(),
            prep = recipe.prepMin?.toString().orEmpty(),
            cook = recipe.cookMin?.toString().orEmpty(),
            total = if (recipe.totalMinIsManual) recipe.totalMin?.toString().orEmpty() else "",
            cuisine = recipe.cuisine.orEmpty(),
            tags = recipe.tags.filter { it.kind == TagKind.TAG }.joinToString(", ") { it.name },
            notes = recipe.notes.orEmpty(),
            coverPath = recipe.coverImagePath,
            video = recipe.videoUrl.orEmpty(),
            cookedWeight = recipe.cookedWeightG?.let { Formats.number(it, locale) }.orEmpty(),
            ingredients = GroupedRows.toRows(
                recipe.ingredients.map { IngredientDraft(it.id, it.originalText, it) to it.groupLabel },
                labelOf = { it.second },
                keyOf = { INGREDIENT_PREFIX + it.first.id },
                headerKey = { INGREDIENT_HEADER_PREFIX + newId() },
            ).map { row -> row.mapItem { it.first } },
            steps = GroupedRows.toRows(
                recipe.steps.map { StepDraft(it.id, it.text, it.timerSeconds, it.text) to it.sectionLabel },
                labelOf = { it.second },
                keyOf = { STEP_PREFIX + it.first.id },
                headerKey = { STEP_HEADER_PREFIX + newId() },
            ).map { row -> row.mapItem { it.first } },
        )

        /** A new recipe starts with one empty ingredient line and one empty step, ready to type. */
        fun blank(newId: () -> String) = EditorForm().addIngredient(newId()).addStep(newId())

        private fun validMinutes(text: String) = text.isBlank() || (Formats.parseMinutes(text)?.let { it >= 0 } ?: false)
    }
}

private fun <A, B> EditorRow<A>.mapItem(transform: (A) -> B): EditorRow<B> = when (this) {
    is EditorRow.Header -> this
    is EditorRow.Item -> EditorRow.Item(key, transform(value))
}

private fun <T> EditorRow<T>.withText(text: String, update: (T) -> T): EditorRow<T> = when (this) {
    is EditorRow.Header -> copy(label = text)
    is EditorRow.Item -> copy(value = update(value))
}

/** Moves the row with key [from] to where [to] is. */
private fun <T> List<EditorRow<T>>.moved(from: String, to: String): List<EditorRow<T>> {
    val fromIndex = indexOfFirst { it.key == from }
    val toIndex = indexOfFirst { it.key == to }
    if (fromIndex < 0 || toIndex < 0) return this
    return toMutableList().apply { add(toIndex, removeAt(fromIndex)) }
}
