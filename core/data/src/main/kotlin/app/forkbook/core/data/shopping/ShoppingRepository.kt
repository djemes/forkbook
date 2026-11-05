package app.forkbook.core.data.shopping

import androidx.room.withTransaction
import app.forkbook.core.data.Clock
import app.forkbook.core.data.db.AisleMemoryEntity
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.db.ShoppingItemEntity
import app.forkbook.core.data.recipe.RecipeRepository
import app.forkbook.core.domain.shopping.Aisles
import app.forkbook.core.domain.shopping.Shopping
import app.forkbook.core.model.Aisle
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.ShoppingItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** The shopping list (SHOP-1, SHOP-2): one list, grouped by recipe, kept on this phone. */
@Singleton
class ShoppingRepository @Inject constructor(
    private val db: ForkbookDatabase,
    private val recipes: RecipeRepository,
    private val clock: Clock,
) {
    private val dao = db.shoppingDao()

    val items: Flow<List<ShoppingItem>> = dao.observe().map { rows -> rows.map { it.toModel() } }

    /** Where the user moved foods, by [Aisles.key]: wins over the rules' guess in the By aisle view. */
    val rememberedAisles: Flow<Map<String, Aisle>> = dao.observeAisles().map { rows -> rows.associate { it.key to it.aisle } }

    /** "Move to aisle": these foods go to [aisle] now and whenever they're on the list again. */
    suspend fun moveToAisle(ids: Collection<String>, aisle: Aisle) {
        val now = clock.now()
        val keys = dao.items(ids.toList()).map { Aisles.key(it.text) }.distinct()
        dao.rememberAisles(keys.map { AisleMemoryEntity(it, aisle, now) })
    }

    /**
     * The lines [picked] from [recipe] at [servings], in the recipe's order (SHOP-1). The stored text stays as written;
     * the scale is applied when shown (CLAUDE.md rule 13). Returns how many were added.
     */
    suspend fun addFromRecipe(recipe: Recipe, picked: Set<String>, servings: Double): Int = db.withTransaction {
        val scale = Shopping.scale(servings, recipe.servings)
        val lines = recipe.ingredients.filter { it.id in picked }
        var position = dao.lastPosition()
        val now = clock.now()
        dao.upsert(
            lines.map { line ->
                ShoppingItemEntity(
                    id = UUID.randomUUID().toString(),
                    text = line.originalText,
                    scale = scale,
                    grams = line.grams,
                    recipeId = recipe.id,
                    recipeTitle = recipe.title,
                    checked = false,
                    position = ++position,
                    createdAt = now,
                    updatedAt = now,
                )
            },
        )
        lines.size
    }

    /**
     * The Library's "Add to shopping list": each recipe at its saved servings, with the lines that start ticked on the
     * recipe page (no "to taste" or optional ones). Returns how many recipes had lines to add.
     */
    suspend fun addRecipes(ids: List<String>): Int = ids.count { id ->
        val recipe = recipes.get(id) ?: return@count false
        val picked = recipe.ingredients.filter { Shopping.startsTicked(it) }.mapTo(HashSet()) { it.id }
        addFromRecipe(recipe, picked, recipe.openingServings) > 0
    }

    /** An item typed by hand (SHOP-2). Blank text adds nothing. */
    suspend fun addText(text: String) {
        val clean = text.trim().takeIf { it.isNotEmpty() } ?: return
        val now = clock.now()
        db.withTransaction {
            dao.upsert(listOf(ShoppingItemEntity(UUID.randomUUID().toString(), clean, 1.0, null, null, null, false, dao.lastPosition() + 1, now, now)))
        }
    }

    /** The user's words replace the item's; what they typed is shown as typed, at scale 1. Blank text changes nothing. */
    suspend fun edit(id: String, text: String) {
        val clean = text.trim().takeIf { it.isNotEmpty() } ?: return
        val item = dao.items(listOf(id)).firstOrNull() ?: return
        dao.upsert(listOf(item.copy(text = clean, scale = 1.0, grams = null, updatedAt = clock.now())))
    }

    suspend fun setChecked(id: String, checked: Boolean) = dao.setChecked(id, checked, clock.now())

    /** Removes [ids] and returns them as they were, for Undo. */
    suspend fun delete(ids: Collection<String>): List<ShoppingItem> = db.withTransaction {
        val gone = dao.items(ids.toList())
        dao.delete(ids.toList())
        gone.sortedBy { it.position }.map { it.toModel() }
    }

    /** "Clear checked": removes every ticked item and returns them, for Undo. */
    suspend fun clearChecked(): List<ShoppingItem> = delete(dao.all().filter { it.checked }.map { it.id })

    /** "Clear all" (8.7): empties the list and returns what was there, for Undo. */
    suspend fun clearAll(): List<ShoppingItem> = delete(dao.all().map { it.id })

    /** Undo: the items come back where they were. */
    suspend fun restore(items: List<ShoppingItem>) = dao.upsert(items.map { it.toEntity() })
}

private fun ShoppingItemEntity.toModel() = ShoppingItem(id, text, scale, grams, recipeId, recipeTitle, checked, position, createdAt, updatedAt)

private fun ShoppingItem.toEntity() = ShoppingItemEntity(id, text, scale, grams, recipeId, recipeTitle, checked, position, createdAt, updatedAt)
