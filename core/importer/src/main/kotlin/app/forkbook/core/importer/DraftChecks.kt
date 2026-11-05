package app.forkbook.core.importer

import app.forkbook.core.domain.ingredient.IngredientLineParser
import app.forkbook.core.model.RecipeDraft
import app.forkbook.core.model.ReviewNeed

/**
 * What a recipe from a file needs a look at before it's in the Library (Phase 8.8). Many recipes at once are added as
 * they are, so only these go to review: what can't be cooked from, what nutrition can't be counted for, and what
 * servings can't be scaled by. The file's own checks (a picture, a duplicate) are the data layer's.
 */
object DraftChecks {

    /** [needs]: why it goes to review, empty when it can be added as it is. [noAmount]: how many lines have no amount. */
    data class Result(val needs: Set<ReviewNeed>, val noAmount: Int)

    fun check(draft: RecipeDraft): Result {
        val noAmount = draft.ingredients.count { lacksAmount(it.text) }
        val needs = buildSet {
            if (!draft.isRecipe) add(ReviewNeed.INCOMPLETE)
            if (noAmount > 0) add(ReviewNeed.NO_AMOUNT)
            if (draft.servings == null) add(ReviewNeed.NO_SERVINGS)
        }
        return Result(needs, noAmount)
    }

    /** "Flour" with nothing to weigh it by; "salt, to taste", "a pinch of nutmeg" and "parsley (optional)" are fine as they are. */
    fun lacksAmount(line: String): Boolean {
        val parsed = IngredientLineParser.parse(line)
        return parsed.quantity == null && parsed.statedGrams == null && !parsed.notCounted
    }
}
