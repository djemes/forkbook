package app.forkbook.core.data.shopping

import androidx.room.withTransaction
import app.forkbook.core.data.Clock
import app.forkbook.core.data.db.AisleMemoryEntity
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.db.ShoppingItemEntity
import app.forkbook.core.data.db.ShoppingNameRuleEntity
import app.forkbook.core.data.recipe.RecipeRepository
import app.forkbook.core.domain.shopping.BuyParts
import app.forkbook.core.domain.shopping.Shopping
import app.forkbook.core.domain.shopping.ShoppingParts
import app.forkbook.core.domain.shopping.ShoppingRow
import app.forkbook.core.domain.shopping.ShoppingRows
import app.forkbook.core.model.Aisle
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.ShoppingItem
import app.forkbook.core.model.ShoppingNameRule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The shopping list (SHOP-1, SHOP-2), kept on this phone. Each item is one contribution; the list merges them into rows
 * when it's shown ([ShoppingRows]). Only what the user did is stored: items, ticks, aisle moves, Merge and Split.
 */
@Singleton
@Suppress("TooManyFunctions") // One function per thing the list does.
class ShoppingRepository @Inject constructor(
    private val db: ForkbookDatabase,
    private val recipes: RecipeRepository,
    private val clock: Clock,
) {
    private val dao = db.shoppingDao()

    val items: Flow<List<ShoppingItem>> = dao.observe().map { rows -> rows.map { it.toModel() } }

    /** Where the user moved foods, by name key: wins over the recipe's aisle and the rules' guess. */
    val rememberedAisles: Flow<Map<String, Aisle>> = dao.observeAisles().map { rows -> rows.associate { it.key to it.aisle } }

    /** Merge and Split, by name key. */
    val rules: Flow<List<ShoppingNameRule>> = dao.observeRules().map { rows -> rows.map { ShoppingNameRule(it.key, it.mergeInto, it.apart) } }

    /** "Move to aisle": these rows' foods go to [aisle] now and whenever they're on the list again. */
    suspend fun moveToAisle(nameKeys: Collection<String>, aisle: Aisle) {
        val now = clock.now()
        dao.rememberAisles(nameKeys.distinct().map { AisleMemoryEntity(it, aisle, now) })
    }

    /**
     * The lines [picked] from [recipe] at [servings], in the recipe's order (SHOP-1). The stored text stays as written;
     * the scale is applied when shown (CLAUDE.md rule 13). What to buy is stored from the line's parts, so a recipe
     * edited or deleted later doesn't change the list. [cookId] is the planned cook they're for. Returns how many were added.
     */
    suspend fun addFromRecipe(recipe: Recipe, picked: Set<String>, servings: Double, cookId: String? = null): Int = db.withTransaction {
        val scale = Shopping.scale(servings, recipe.servings)
        val lines = recipe.ingredients.filter { it.id in picked }
        var position = dao.lastPosition()
        val now = clock.now()
        dao.upsert(
            lines.map { line ->
                entity(line.originalText, ShoppingParts.of(line), ++position, now).copy(
                    scale = scale,
                    grams = line.grams,
                    recipeId = recipe.id,
                    recipeTitle = recipe.title,
                    cookId = cookId,
                )
            },
        )
        lines.size
    }

    /** Whether [recipeId] already has items on the list: adding it again asks first. */
    suspend fun isOnList(recipeId: String): Boolean = dao.countForRecipe(recipeId) > 0

    /**
     * The Library's "Add to shopping list": each recipe at its saved servings, with the lines that start ticked on the
     * recipe page (no "to taste", optional or [hidden] staples). Returns how many recipes had lines to add.
     */
    suspend fun addRecipes(ids: List<String>, hidden: Collection<String> = emptyList()): Int = ids.count { id ->
        val recipe = recipes.get(id) ?: return@count false
        val picked = recipe.ingredients.filter { Shopping.startsTicked(it, hidden) }.mapTo(HashSet()) { it.id }
        addFromRecipe(recipe, picked, recipe.openingServings) > 0
    }

    /** An item typed by hand (SHOP-2), read by the rules for what it buys. Blank text adds nothing. */
    suspend fun addText(text: String) {
        val clean = text.trim().takeIf { it.isNotEmpty() } ?: return
        val now = clock.now()
        db.withTransaction { dao.upsert(listOf(entity(clean, ShoppingParts.of(clean), dao.lastPosition() + 1, now))) }
    }

    /**
     * The user's words replace the item's; what they typed is shown as typed, at scale 1, and read again for what it buys.
     * It stays with its recipe, so the recipe's chip still takes it off, but no longer follows the plan. Blank text
     * changes nothing.
     */
    suspend fun edit(id: String, text: String) {
        val clean = text.trim().takeIf { it.isNotEmpty() } ?: return
        val item = dao.items(listOf(id)).firstOrNull() ?: return
        val edited = entity(clean, ShoppingParts.of(clean), item.position, item.createdAt)
        dao.upsert(listOf(edited.copy(id = item.id, recipeId = item.recipeId, recipeTitle = item.recipeTitle, checked = item.checked, updatedAt = clock.now())))
    }

    /** Ticks or unticks every item of a row. */
    suspend fun setChecked(ids: Collection<String>, checked: Boolean) = dao.setChecked(ids.toList(), checked, clock.now())

    /** Removes [ids] and returns them as they were, for Undo. */
    suspend fun delete(ids: Collection<String>): List<ShoppingItem> = db.withTransaction {
        val gone = dao.items(ids.toList())
        dao.delete(ids.toList())
        gone.sortedBy { it.position }.map { it.toModel() }
    }

    /** A recipe chip's ×: only that recipe's items go, returned for Undo. */
    suspend fun removeRecipe(key: String): List<ShoppingItem> = delete(dao.all().map { it.toModel() }.filter { it.fromRecipe && ShoppingRows.recipeKey(it) == key }.map { it.id })

    /** "Clear checked items": removes every ticked item and returns them, for Undo. */
    suspend fun clearChecked(): List<ShoppingItem> = delete(dao.all().filter { it.checked }.map { it.id })

    /** "Clear all" (8.7): empties the list and returns what was there, for Undo. */
    suspend fun clearAll(): List<ShoppingItem> = delete(dao.all().map { it.id })

    /** Undo: the items come back where they were. */
    suspend fun restore(items: List<ShoppingItem>) = dao.upsert(items.map { it.toEntity() })

    /** "Merge": [rows] become one, under the first one's name, now and next time. */
    suspend fun merge(rows: List<ShoppingRow>) {
        val now = clock.now()
        val (apartCleared, merges) = ShoppingRows.merge(rows).partition { it.mergeInto == null }
        db.withTransaction {
            dao.deleteRules(apartCleared.map { it.key })
            dao.upsertRules(merges.map { ShoppingNameRuleEntity(it.key, it.mergeInto, it.apart, now) })
        }
    }

    /** "Split": the row's merged names go back to their own rows, or one name's recipes are kept apart. */
    suspend fun split(row: ShoppingRow) {
        val now = clock.now()
        db.withTransaction {
            val current = dao.rules().map { ShoppingNameRule(it.key, it.mergeInto, it.apart) }
            val (keep, drop) = ShoppingRows.split(row, current)
            dao.deleteRules(drop)
            dao.upsertRules(keep.map { ShoppingNameRuleEntity(it.key, it.mergeInto, it.apart, now) })
        }
    }

    private fun entity(text: String, parts: BuyParts, position: Long, now: Long) = ShoppingItemEntity(
        id = UUID.randomUUID().toString(),
        text = text,
        scale = 1.0,
        grams = null,
        recipeId = null,
        recipeTitle = null,
        checked = false,
        position = position,
        createdAt = now,
        updatedAt = now,
        name = parts.name,
        quantity = parts.quantity,
        quantityMax = parts.quantityMax,
        unit = parts.unit,
        aisle = parts.aisle,
        estimate = parts.estimate,
        forName = parts.forName,
    )
}

private fun ShoppingItemEntity.toModel() = ShoppingItem(
    id, text, scale, grams, recipeId, recipeTitle, checked, position, createdAt, updatedAt, name, quantity, quantityMax, unit, aisle, estimate, forName, cookId,
)

private fun ShoppingItem.toEntity() = ShoppingItemEntity(
    id, text, scale, grams, recipeId, recipeTitle, checked, position, createdAt, updatedAt, name, quantity, quantityMax, unit, aisle, estimate, forName, cookId,
)
