package app.forkbook.core.data.recipe

import androidx.room.withTransaction
import app.forkbook.core.data.Clock
import app.forkbook.core.data.db.ForkbookDatabase
import javax.inject.Inject
import javax.inject.Singleton

/** "Done cooking" (CK-11). Touches the date, the count and the notes, and nothing a recipe's nutrition depends on. */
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
}
