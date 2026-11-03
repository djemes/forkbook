package app.forkbook.core.data.recipe

import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.db.GroupSourceRow
import app.forkbook.core.domain.groups.GroupSignals
import app.forkbook.core.domain.groups.RecipeGrouper
import app.forkbook.core.model.CuisineGroup
import app.forkbook.core.model.GroupCorrection
import app.forkbook.core.model.RecipeGroups
import app.forkbook.core.model.TypeGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Each saved recipe's cuisine and type (LIB-12), worked out by [RecipeGrouper] when the Library needs them. Never
 * stored: only the user's correction is, on the recipe. Results are kept in memory per recipe until its row changes,
 * so a new or edited recipe is placed on its own, and an app update with better word lists places every recipe again.
 */
@Singleton
class RecipeGroupsRepository @Inject constructor(db: ForkbookDatabase) {
    private val dao = db.recipeDao()
    private val lock = Mutex()
    private val cache = HashMap<String, Pair<GroupSourceRow, RecipeGroups>>()

    /** Every recipe's groups, by recipe id. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeGroups(): Flow<Map<String, RecipeGroups>> =
        dao.observeGroupSources().distinctUntilChanged().mapLatest { rows -> groupsOf(rows) }.distinctUntilChanged()

    /** One-shot form of [observeGroups]. */
    suspend fun groups(): Map<String, RecipeGroups> = observeGroups().first()

    private suspend fun groupsOf(rows: List<GroupSourceRow>): Map<String, RecipeGroups> = lock.withLock {
        val changed = rows.filter { cache[it.id]?.first != it }
        if (changed.isNotEmpty()) {
            val signals = signalsOf(changed)
            withContext(Dispatchers.Default) {
                changed.forEach { row ->
                    val correction = GroupCorrection(CuisineGroup.fromId(row.groupCuisine), TypeGroup.fromId(row.groupType))
                    cache[row.id] = row to RecipeGrouper.groups(signals.getValue(row.id), correction)
                }
            }
        }
        val ids = rows.mapTo(HashSet()) { it.id }
        cache.keys.retainAll(ids)
        rows.associate { it.id to cache.getValue(it.id).second }
    }

    private suspend fun signalsOf(rows: List<GroupSourceRow>): Map<String, GroupSignals> {
        val ingredients = HashMap<String, MutableList<String>>()
        val steps = HashMap<String, MutableList<String>>()
        val tags = HashMap<String, MutableList<String>>()
        // SQLite caps the number of bound arguments; read in chunks.
        rows.map { it.id }.chunked(CHUNK).forEach { ids ->
            dao.ingredientNamesOf(ids).forEach { ingredients.getOrPut(it.recipeId) { mutableListOf() } += it.name }
            dao.stepTextsOf(ids).forEach { steps.getOrPut(it.recipeId) { mutableListOf() } += it.text }
            dao.tagNamesOf(ids).forEach { tags.getOrPut(it.recipeId) { mutableListOf() } += it.text }
        }
        return rows.associate { row ->
            row.id to GroupSignals(
                title = row.title,
                cuisine = row.cuisine,
                description = row.description,
                tags = tags[row.id].orEmpty(),
                ingredients = ingredients[row.id].orEmpty(),
                steps = steps[row.id].orEmpty(),
            )
        }
    }

    private companion object {
        const val CHUNK = 500
    }
}
