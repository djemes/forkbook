package app.forkbook.core.data.recipe

import androidx.room.withTransaction
import app.forkbook.core.data.Clock
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.db.RecipeSourceRow
import app.forkbook.core.data.db.RecipeTagEntity
import app.forkbook.core.data.db.TagEntity
import app.forkbook.core.data.image.CoverImageStore
import app.forkbook.core.data.nutrition.NutritionRepository
import app.forkbook.core.domain.Pins
import app.forkbook.core.domain.RecipeRules
import app.forkbook.core.model.GroupCorrection
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.Tag
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Reads and writes single recipes. Repositories are the only layer that touches Room (Forkcast's pattern). */
/** A new random recipe, ingredient or step ID. */
fun newRecipeId(): String = UUID.randomUUID().toString()

@Singleton
@Suppress("TooManyFunctions") // One function per thing a screen does to a saved recipe.
class RecipeRepository @Inject constructor(
    private val db: ForkbookDatabase,
    private val covers: CoverImageStore,
    private val clock: Clock,
    private val nutrition: NutritionRepository,
) {
    private val dao = db.recipeDao()
    private val nutritionDao = db.nutritionDao()

    fun observeRecipe(id: String): Flow<Recipe?> = dao.observeRecipe(id)
        .map { it?.recipe?.toModel(it.ingredients, it.steps, it.tags) }
        .distinctUntilChanged()

    suspend fun get(id: String): Recipe? = dao.recipe(id)?.toModel(dao.ingredients(id), dao.steps(id), dao.tags(id))

    /**
     * Saves a new or edited recipe and returns it as stored. It must pass [RecipeRules.problems]. Ingredients are
     * parsed, matched and weighed first (Phase 2): a line whose text didn't change keeps its food and the weight
     * the user set. A replaced cover image is deleted once no recipe uses it.
     */
    suspend fun save(recipe: Recipe): Recipe {
        val normalized = RecipeRules.normalizedForSave(recipe, clock.now())
        require(RecipeRules.problems(normalized).isEmpty()) { "Recipe can't be saved: ${RecipeRules.problems(normalized)}" }
        val previous = get(recipe.id)
        val oldCover = previous?.coverImagePath
        // A pin is the Library's, not the recipe's text: what's stored wins over a page opened before it changed.
        val resolved = nutrition.resolve(normalized, previous).recipe.copy(pinOrder = previous?.pinOrder)
        val saved = db.withTransaction { write(resolved) }
        if (oldCover != null && oldCover != saved.coverImagePath) discardCoverIfUnused(oldCover)
        return saved
    }

    /** A copy of the recipe with its own cover file (LIB-2). Returns the copy's ID. */
    suspend fun duplicate(id: String, copyTitle: (String) -> String): String? {
        val original = get(id) ?: return null
        val copy = RecipeRules.duplicate(original, ::newRecipeId, copyTitle, clock.now())
            .copy(coverImagePath = original.coverImagePath?.let { covers.copy(it) })
        db.withTransaction { write(copy) }
        return copy.id
    }

    /**
     * Deletes a recipe and returns it, so the caller can [restore] it (undo). Its cover file stays until
     * [forget] is called for it.
     */
    suspend fun delete(id: String): Recipe? {
        val snapshot = get(id) ?: return null
        db.withTransaction {
            dao.deleteFts(id)
            dao.deleteRecipe(id)
            dao.deleteUnusedTags()
        }
        return snapshot
    }

    /** Puts a deleted recipe back exactly as it was. */
    suspend fun restore(snapshot: Recipe) {
        db.withTransaction { write(snapshot) }
    }

    /** The undo window for a deleted recipe has passed: delete its cover file and food snapshots if nothing else uses them. */
    suspend fun forget(snapshot: Recipe) {
        if (dao.recipe(snapshot.id) != null) return
        snapshot.coverImagePath?.let { discardCoverIfUnused(it) }
        nutritionDao.deleteUnusedFoods()
    }

    /**
     * Recipes from a recipe file (IMP-14), each already given new IDs ([app.forkbook.core.domain.RecipeRules.received]),
     * written together. The foods they use must be stored first: nutrition is calculated from them as on any save.
     */
    suspend fun addAll(recipes: List<Recipe>) {
        db.withTransaction { recipes.forEach { write(it) } }
    }

    suspend fun setFavorite(id: String, favorite: Boolean) = dao.setFavorite(id, favorite)

    /** "Pin to top" (LIB-13): [ids] go above every recipe already pinned, in this order. */
    suspend fun pin(ids: List<String>) = db.withTransaction {
        Pins.atTop(dao.minPinOrder(), ids).forEach { (id, order) -> dao.setPinOrder(id, order) }
    }

    /** Unpins [ids] and returns where each was, for [restorePins] (Undo). */
    suspend fun unpin(ids: List<String>): Map<String, Long> = db.withTransaction {
        ids.mapNotNull { id -> dao.pinOrder(id)?.let { id to it } }.toMap().also { was -> was.keys.forEach { dao.setPinOrder(it, null) } }
    }

    /** Puts pins back where they were (Undo). */
    suspend fun restorePins(orders: Map<String, Long>) = db.withTransaction { orders.forEach { (id, order) -> dao.setPinOrder(id, order) } }

    /** "Reorder" on the Pinned heading: [ids], the pinned recipes on screen, top first. Ones the filters hide stay put. */
    suspend fun reorderPins(ids: List<String>) = db.withTransaction {
        Pins.inOrder(Pins.spliced(dao.pinnedIds(), ids)).forEach { (id, order) -> dao.setPinOrder(id, order) }
    }

    /**
     * A downloaded picture as the cover of a recipe that still has none (Phase 8.10). False when the recipe is gone or
     * got a cover meanwhile: the caller deletes the picture.
     */
    suspend fun setCoverIfNone(id: String, path: String): Boolean = dao.setCoverIfNone(id, path, clock.now()) > 0

    /**
     * A video found for a saved recipe ("Find videos for my recipes", Phase 8.15): set only while it still has none, so
     * one the user added or removed meanwhile stays as they left it. An edit, so Merge carries it.
     */
    suspend fun setVideoIfNone(id: String, url: String): Boolean = dao.setVideoIfNone(id, url, clock.now()) > 0

    /** Saved recipes with a web page as their source and no video, for "Find videos for my recipes". */
    suspend fun withoutVideo(): List<RecipeSourceRow> = dao.withoutVideo()

    /** "Change group" (LIB-12): only the correction is stored; Automatic clears it. */
    suspend fun setGroupCorrection(id: String, correction: GroupCorrection) =
        dao.setGroupCorrection(id, correction.cuisine?.id, correction.type?.id, clock.now())

    /** Writes the recipe and all its rows as given. Call inside a transaction. */
    private suspend fun write(recipe: Recipe): Recipe {
        val stored = recipe.copy(tags = recipe.tags.distinctBy { it.kind to it.name.lowercase() }.map { resolveTag(it) })
        val summary = nutrition.summary(nutrition.calculate(stored, nutrition.foodsFor(stored)))
        dao.upsertRecipe(stored.toEntity(summary))
        dao.deleteIngredients(stored.id)
        dao.deleteSteps(stored.id)
        dao.deleteRecipeTags(stored.id)
        dao.insertIngredients(stored.ingredients.mapIndexed { i, ingredient -> ingredient.toEntity(stored.id, i) })
        dao.insertSteps(stored.steps.mapIndexed { i, step -> step.toEntity(stored.id, i) })
        dao.insertRecipeTags(stored.tags.map { RecipeTagEntity(stored.id, it.id) })
        dao.deleteUnusedTags()
        dao.deleteFts(stored.id)
        dao.insertFts(stored.toFts())
        return stored
    }

    /** An existing tag with the same name and kind (any case), or this one, newly stored. */
    private suspend fun resolveTag(tag: Tag): Tag {
        val name = tag.name.trim()
        dao.findTag(name, tag.kind)?.let { return it.toModel() }
        val entity = TagEntity(tag.id, name, tag.kind)
        dao.insertTag(entity)
        return entity.toModel()
    }

    private suspend fun discardCoverIfUnused(path: String) {
        if (dao.coverUses(path) == 0) covers.delete(path)
    }
}
