package app.forkbook.core.data.taste

import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.db.GroupSourceRow
import app.forkbook.core.data.recipe.RecipeGroupsRepository
import app.forkbook.core.domain.taste.IngredientText
import app.forkbook.core.domain.taste.RecipeTraits
import app.forkbook.core.model.RecipeGroups
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What each saved recipe is made of, as the word lists read it (PLAN-15). As [RecipeGroupsRepository]: never stored, kept
 * in memory until the recipe changes, so a new word list in an update reads every recipe again.
 */
@Singleton
class RecipeTraitsRepository @Inject constructor(db: ForkbookDatabase, private val groups: RecipeGroupsRepository) {
    private val dao = db.recipeDao()
    private val lock = Mutex()
    private val cache = HashMap<String, Triple<GroupSourceRow, RecipeGroups, RecipeTraits>>()

    /** Every recipe's traits, by recipe ID. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(): Flow<Map<String, RecipeTraits>> =
        combine(dao.observeGroupSources().distinctUntilChanged(), groups.observeGroups()) { rows, g -> rows to g }.mapLatest { (rows, g) -> read(rows, g) }.distinctUntilChanged()

    private suspend fun read(rows: List<GroupSourceRow>, groups: Map<String, RecipeGroups>): Map<String, RecipeTraits> = lock.withLock {
        val changed = rows.filter { row -> cache[row.id].let { it?.first != row || it.second != (groups[row.id] ?: RecipeGroups()) } }
        // SQLite caps the number of bound arguments; read in chunks.
        changed.chunked(CHUNK).forEach { chunk ->
            val ids = chunk.map { it.id }
            val lines = dao.ingredientTextsOf(ids).groupBy { it.recipeId }
            val steps = dao.stepTextsOf(ids).groupBy { it.recipeId }
            withContext(Dispatchers.Default) {
                chunk.forEach { row ->
                    val g = groups[row.id] ?: RecipeGroups()
                    val texts = lines[row.id].orEmpty().map { IngredientText(it.name, it.originalText, it.isOptional) }
                    cache[row.id] = Triple(row, g, RecipeTraits.of(row.title, texts, steps[row.id].orEmpty().map { it.text }, g))
                }
            }
        }
        val ids = rows.mapTo(HashSet()) { it.id }
        cache.keys.retainAll(ids)
        rows.associate { it.id to cache.getValue(it.id).third }
    }

    private companion object {
        const val CHUNK = 500
    }
}
