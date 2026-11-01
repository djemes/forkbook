package app.forkbook.core.data.recipe

import androidx.room.withTransaction
import app.forkbook.core.data.Clock
import app.forkbook.core.data.db.ForkbookDatabase
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What cooking leaves on a recipe without editing it: "Done cooking" (CK-11) and the default servings (Phase 4.6).
 * Touches nothing a recipe's nutrition depends on, and not its updated date.
 */
@Singleton
class CookingRecord @Inject constructor(private val db: ForkbookDatabase, private val clock: Clock) {
    private val dao = db.recipeDao()

    /** [note] joins the recipe's notes, where search finds it too. */
    suspend fun markCooked(id: String, note: String?) = db.withTransaction {
        val recipe = dao.recipe(id) ?: return@withTransaction
        val notes = listOfNotNull(recipe.notes?.takeIf { it.isNotBlank() }, note?.takeIf { it.isNotBlank() }).joinToString("\n").ifEmpty { null }
        dao.setCooked(id, clock.now(), recipe.timesCooked + 1, notes)
        val updated = checkNotNull(dao.recipe(id)).toModel(dao.ingredients(id), dao.steps(id), dao.tags(id))
        dao.deleteFts(id)
        dao.insertFts(updated.toFts())
    }

    /** "Save as default servings". Null goes back to the recipe's own number. The recipe's text stays as written (rule 13). */
    suspend fun setPreferredServings(id: String, servings: Double?) = dao.setPreferredServings(id, servings)
}
