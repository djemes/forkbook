package app.forkbook.core.data.recipe

import androidx.room.withTransaction
import app.forkbook.core.data.Clock
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.db.TasteSignalEntity
import app.forkbook.core.data.plan.PlanUpkeep
import app.forkbook.core.model.Rating
import app.forkbook.core.model.TasteSignalKind
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What cooking leaves on a recipe without editing it: "Done cooking" (CK-11), a rating (LIB-9) and the default servings
 * (Phase 4.6). Touches nothing a recipe's nutrition depends on, and not its updated date.
 */
@Singleton
class CookingRecord @Inject constructor(private val db: ForkbookDatabase, private val clock: Clock, private val plan: PlanUpkeep) {
    private val dao = db.recipeDao()

    /**
     * [note] joins the recipe's notes, where search finds it too. What the plan has for this recipe today is cooked with
     * it, unless the plan says which one itself ([planned] false).
     */
    suspend fun markCooked(id: String, note: String?, planned: Boolean = true) = db.withTransaction {
        val recipe = dao.recipe(id) ?: return@withTransaction
        val notes = listOfNotNull(recipe.notes?.takeIf { it.isNotBlank() }, note?.takeIf { it.isNotBlank() }).joinToString("\n").ifEmpty { null }
        dao.setCooked(id, clock.now(), recipe.timesCooked + 1, notes)
        val updated = checkNotNull(dao.recipe(id)).toModel(dao.ingredients(id), dao.steps(id), dao.tags(id))
        dao.deleteFts(id)
        dao.insertFts(updated.toFts())
        dao.upsertSignal(signal(newRecipeId(), id, recipe.title, TasteSignalKind.COOKED, null))
        if (planned) plan.cookedToday(id)
    }

    /** What [markCooked] changes on a recipe, before it does, for the plan's Undo. */
    class Before internal constructor(internal val recipeId: String, internal val lastCookedAt: Long?, internal val timesCooked: Int, internal val signals: Set<String>)

    internal suspend fun before(id: String): Before? = dao.recipe(id)?.let { Before(id, it.lastCookedAt, it.timesCooked, dao.signalIds(id).toSet()) }

    internal suspend fun restore(before: Before) {
        dao.restoreCooked(before.recipeId, before.lastCookedAt, before.timesCooked)
        dao.deleteSignals(dao.signalIds(before.recipeId) - before.signals)
    }

    /** "Loved it", "Liked it" or "Not again" (LIB-9); null takes the rating back. */
    suspend fun setRating(id: String, rating: Rating?) = db.withTransaction {
        val recipe = dao.recipe(id)?.takeIf { it.rating != rating } ?: return@withTransaction
        dao.setRating(id, rating)
        dao.upsertSignal(signal(TasteSignalEntity.ratedId(id), id, recipe.title, TasteSignalKind.RATED, rating?.name))
    }

    private fun signal(id: String, recipeId: String, title: String, kind: TasteSignalKind, value: String?) =
        TasteSignalEntity(id, recipeId, title, kind, value, reason = null, at = clock.now())

    /** "Save as default servings". Null goes back to the recipe's own number. The recipe's text stays as written (rule 13). */
    suspend fun setPreferredServings(id: String, servings: Double?) = dao.setPreferredServings(id, servings)
}
