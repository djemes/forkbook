package app.forkbook.core.data.plan

import androidx.room.withTransaction
import app.forkbook.core.data.Clock
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.db.ShoppingItemEntity
import app.forkbook.core.data.recipe.RecipeRepository
import app.forkbook.core.data.shopping.ShoppingRepository
import app.forkbook.core.domain.plan.CookOnList
import app.forkbook.core.domain.plan.PlanShoppingChanges
import app.forkbook.core.domain.shopping.Shopping
import app.forkbook.core.model.PlannedCook
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The plan on the shopping list (PLAN-7). A cook is added once, for the servings that are made, so leftovers add nothing.
 * When the plan changes the list only offers to follow, and what's ticked always stays.
 */
@Singleton
class PlanShoppingRepository @Inject constructor(
    private val db: ForkbookDatabase,
    private val recipes: RecipeRepository,
    private val shopping: ShoppingRepository,
    private val clock: Clock,
) {
    private val dao = db.planDao()
    private val items = db.shoppingDao()

    /** What the list holds for each planned cook. */
    val onList: Flow<List<CookOnList>> = items.observe().map { rows ->
        rows.filter { it.cookId != null }.groupBy { it.cookId!! }.map { (id, of) -> CookOnList(id, of.first().recipeTitle.orEmpty(), of.any { !it.checked }) }
    }

    /** Of [recipeIds], the ones already on the list without the plan: adding them again starts unticked. */
    suspend fun alreadyOnList(recipeIds: Collection<String>): Set<String> = recipeIds.filterTo(HashSet()) { shopping.isOnList(it) }

    /** Each cook's ingredients at the servings it makes, without what starts unticked ([hidden] staples too). Returns how many were added. */
    suspend fun add(cooks: List<PlannedCook>, hidden: Collection<String>): Int = db.withTransaction { cooks.count { addOne(it, hidden) } }

    private suspend fun addOne(cook: PlannedCook, hidden: Collection<String>): Boolean {
        val recipe = cook.recipeId?.let { recipes.get(it) } ?: return false
        val picked = recipe.ingredients.filter { Shopping.startsTicked(it, hidden) }.mapTo(HashSet()) { it.id }
        shopping.addFromRecipe(recipe, picked, cook.servings, cook.id)
        dao.setShopped(cook.id, cook.servings, clock.now())
        return true
    }

    /**
     * "Update list": new cooks are added, changed ones take their new servings, and what's no longer planned goes unless
     * it's ticked. Returns the plan's items as they were, for Undo.
     */
    suspend fun apply(changes: PlanShoppingChanges, hidden: Collection<String>): ShoppingUndo = db.withTransaction {
        val undo = remember(changes)
        val now = clock.now()
        changes.resize.forEach { cook ->
            val recipe = cook.recipeId?.let { recipes.get(it) } ?: return@forEach
            val scale = Shopping.scale(cook.servings, recipe.servings)
            items.upsert(items.forCooks(listOf(cook.id)).filter { !it.checked }.map { it.copy(scale = scale, updatedAt = now) })
            dao.setShopped(cook.id, cook.servings, now)
        }
        val gone = items.forCooks(changes.remove.map { it.cookId })
        items.delete(gone.filter { !it.checked }.map { it.id })
        items.upsert(gone.filter { it.checked }.map { it.copy(cookId = null, updatedAt = now) })
        changes.add.forEach { addOne(it, hidden) }
        undo
    }

    /** "Not now": the list stays as it is, and these changes aren't offered again. */
    suspend fun dismiss(changes: PlanShoppingChanges) = db.withTransaction {
        val now = clock.now()
        (changes.add + changes.resize).forEach { dao.setShopped(it.id, it.servings, now) }
        items.upsert(items.forCooks(changes.remove.map { it.cookId }).map { it.copy(cookId = null, updatedAt = now) })
    }

    suspend fun undo(undo: ShoppingUndo) = db.withTransaction {
        items.delete(items.forCooks(undo.cookIds).map { it.id })
        items.upsert(undo.items)
        val now = clock.now()
        undo.shopped.forEach { (id, servings) -> dao.setShopped(id, servings, now) }
    }

    private suspend fun remember(changes: PlanShoppingChanges): ShoppingUndo {
        val planned = (changes.add + changes.resize).map { it.id }
        val ids = planned + changes.remove.map { it.cookId }
        return ShoppingUndo(ids, items.forCooks(ids), planned.associateWith { dao.cook(it)?.shoppedServings })
    }
}

/** The plan's items on the list before an update. */
class ShoppingUndo internal constructor(
    internal val cookIds: List<String>,
    internal val items: List<ShoppingItemEntity>,
    internal val shopped: Map<String, Double?>,
)
