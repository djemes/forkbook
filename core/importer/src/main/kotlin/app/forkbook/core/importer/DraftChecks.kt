package app.forkbook.core.importer

import app.forkbook.core.domain.ingredient.IngredientLineParser
import app.forkbook.core.domain.ingredient.IngredientSplitter
import app.forkbook.core.model.IngredientParts
import app.forkbook.core.model.RecipeDraft
import app.forkbook.core.model.ReviewNeed

/**
 * What a recipe from a file needs a look at before it's in the Library (Phase 8.8). Many recipes at once are added as
 * they are, so only these go to review: what can't be cooked from, what nutrition can't be counted for, and what
 * servings can't be scaled by. Since recipe format 2 (Phase 8.17) also: a line the rules can't split with confidence,
 * and JSON that didn't follow the format. The file's own checks (a picture, a duplicate) are the data layer's.
 */
object DraftChecks {

    /**
     * [needs]: why it goes to review, empty when it can be added as it is. [noAmount]: how many lines have no amount.
     * [unclear]: the lines to check, as written.
     */
    data class Result(val needs: Set<ReviewNeed>, val noAmount: Int, val unclear: List<String> = emptyList())

    fun check(draft: RecipeDraft): Result {
        val noAmount = draft.ingredients.count { line -> !partsSayEnough(line.parts) && lacksAmount(line.text) }
        val unclear = unclearLines(draft)
        val needs = buildSet {
            if (!draft.isRecipe) add(ReviewNeed.INCOMPLETE)
            if (noAmount > 0) add(ReviewNeed.NO_AMOUNT)
            if (draft.servings == null) add(ReviewNeed.NO_SERVINGS)
            if (unclear.isNotEmpty()) add(ReviewNeed.UNCLEAR_LINES)
            if (draft.formatProblems.isNotEmpty()) add(ReviewNeed.FORMAT)
        }
        return Result(needs, noAmount, unclear)
    }

    /** A line with its parts has an amount when they say so, or says it needs none. */
    private fun partsSayEnough(parts: IngredientParts?): Boolean = parts != null && (parts.quantity != null || parts.toTaste || parts.optional)

    /**
     * The lines the rules couldn't split with confidence, as written. A line that came with its parts was split by its
     * source, so only lines without them are looked at.
     */
    fun unclearLines(draft: RecipeDraft): List<String> =
        draft.ingredients.filter { it.parts == null && it.text.isNotBlank() && IngredientSplitter.split(it.text).ambiguous }.map { it.text }

    /** "Flour" with nothing to weigh it by; "salt, to taste", "a pinch of nutmeg" and "parsley (optional)" are fine as they are. */
    fun lacksAmount(line: String): Boolean {
        val parsed = IngredientLineParser.parse(line)
        return parsed.quantity == null && parsed.statedGrams == null && !parsed.notCounted
    }
}
