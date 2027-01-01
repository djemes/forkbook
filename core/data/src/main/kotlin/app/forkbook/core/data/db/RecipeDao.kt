package app.forkbook.core.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteQuery
import app.forkbook.core.model.Rating
import app.forkbook.core.model.TagKind
import kotlinx.coroutines.flow.Flow

/** All recipe SQL in one place. The repositories group it by use. */
@Dao
interface RecipeDao {

    // ---- Library

    /** Built by [LibrarySql]: search, filters and sort vary, so the SQL is assembled at runtime. */
    @RawQuery(observedEntities = [RecipeEntity::class, RecipeTagEntity::class, RecipeFtsEntity::class])
    fun observeSummaries(query: SupportSQLiteQuery): Flow<List<RecipeSummaryRow>>

    @RawQuery
    suspend fun summaries(query: SupportSQLiteQuery): List<RecipeSummaryRow>

    /** Recipe ids, from [LibrarySql.ftsIds]. */
    @RawQuery
    suspend fun ids(query: SupportSQLiteQuery): List<String>

    @Query("SELECT recipe_ingredient.recipeId, recipe_ingredient.name FROM recipe_ingredient JOIN recipe ON recipe.id = recipe_ingredient.recipeId WHERE recipe.isDraft = 0")
    suspend fun ingredientNames(): List<IngredientNameRow>

    // ---- Groups (LIB-12)

    @Query("SELECT id, title, cuisine, description, updatedAt, groupCuisine, groupType FROM recipe WHERE isDraft = 0")
    fun observeGroupSources(): Flow<List<GroupSourceRow>>

    @Query("SELECT recipeId, name FROM recipe_ingredient WHERE recipeId IN (:ids)")
    suspend fun ingredientNamesOf(ids: List<String>): List<IngredientNameRow>

    @Query("SELECT recipeId, name, originalText, isOptional FROM recipe_ingredient WHERE recipeId IN (:ids) ORDER BY position")
    suspend fun ingredientTextsOf(ids: List<String>): List<IngredientTextRow>

    /** Recipes with an amount an AI estimated: their numbers carry "≈". */
    @Query("SELECT DISTINCT recipeId FROM recipe_ingredient WHERE gramsSource = 'AI_ESTIMATE'")
    suspend fun estimatedRecipes(): List<String>

    @Query("SELECT recipeId, text FROM recipe_step WHERE recipeId IN (:ids) ORDER BY position")
    suspend fun stepTextsOf(ids: List<String>): List<RecipeTextRow>

    @Query("SELECT recipe_tag.recipeId AS recipeId, tag.name AS text FROM recipe_tag JOIN tag ON tag.id = recipe_tag.tagId WHERE recipe_tag.recipeId IN (:ids)")
    suspend fun tagNamesOf(ids: List<String>): List<RecipeTextRow>

    /** "Change group": an edit, so a backup merge carries it to another phone. */
    @Query("UPDATE recipe SET groupCuisine = :cuisine, groupType = :type, updatedAt = :at WHERE id = :id")
    suspend fun setGroupCorrection(id: String, cuisine: String?, type: String?, at: Long)

    @Query("SELECT * FROM tag WHERE id IN (SELECT tagId FROM recipe_tag)")
    fun observeUsedTags(): Flow<List<TagEntity>>

    // ---- One recipe

    /** The recipe and all its rows, read in one transaction so an edit never shows half-applied. */
    @Transaction
    @Query("SELECT * FROM recipe WHERE id = :id")
    fun observeRecipe(id: String): Flow<RecipeWithRows?>

    @Query("SELECT * FROM recipe WHERE id = :id")
    suspend fun recipe(id: String): RecipeEntity?

    /** Done cooking. `updatedAt` stays: this isn't an edit. */
    @Query("UPDATE recipe SET lastCookedAt = :at, timesCooked = :times, notes = :notes WHERE id = :id")
    suspend fun setCooked(id: String, at: Long, times: Int, notes: String?)

    /** Undo of "Mark as cooked" on the plan. */
    @Query("UPDATE recipe SET lastCookedAt = :at, timesCooked = :times WHERE id = :id")
    suspend fun restoreCooked(id: String, at: Long?, times: Int)

    @Query("SELECT id FROM taste_signal WHERE recipeId = :recipeId AND kind = 'COOKED'")
    suspend fun signalIds(recipeId: String): List<String>

    @Query("DELETE FROM taste_signal WHERE id IN (:ids)")
    suspend fun deleteSignals(ids: List<String>)

    @Query("SELECT * FROM recipe_ingredient WHERE recipeId = :id ORDER BY position")
    suspend fun ingredients(id: String): List<IngredientEntity>

    @Query("SELECT * FROM recipe_step WHERE recipeId = :id ORDER BY position")
    suspend fun steps(id: String): List<StepEntity>

    @Query("SELECT tag.* FROM tag JOIN recipe_tag ON recipe_tag.tagId = tag.id WHERE recipe_tag.recipeId = :id")
    suspend fun tags(id: String): List<TagEntity>

    @Query("SELECT COUNT(*) FROM recipe WHERE coverImagePath = :path")
    suspend fun coverUses(path: String): Int

    // ---- Writes (the repository wraps these in transactions)

    @Upsert
    suspend fun upsertRecipe(recipe: RecipeEntity)

    @Insert
    suspend fun insertIngredients(ingredients: List<IngredientEntity>)

    @Insert
    suspend fun insertSteps(steps: List<StepEntity>)

    @Insert
    suspend fun insertRecipeTags(links: List<RecipeTagEntity>)

    @Query("DELETE FROM recipe_ingredient WHERE recipeId = :id")
    suspend fun deleteIngredients(id: String)

    @Query("DELETE FROM recipe_step WHERE recipeId = :id")
    suspend fun deleteSteps(id: String)

    @Query("DELETE FROM recipe_tag WHERE recipeId = :id")
    suspend fun deleteRecipeTags(id: String)

    @Query("SELECT * FROM tag WHERE name = :name COLLATE NOCASE AND kind = :kind LIMIT 1")
    suspend fun findTag(name: String, kind: TagKind): TagEntity?

    @Insert
    suspend fun insertTag(tag: TagEntity)

    @Query("DELETE FROM tag WHERE id NOT IN (SELECT tagId FROM recipe_tag)")
    suspend fun deleteUnusedTags()

    @Query("DELETE FROM recipe WHERE id = :id")
    suspend fun deleteRecipe(id: String)

    @Query("UPDATE recipe SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: String, favorite: Boolean)

    /** "Pin to top" (LIB-13): null unpins. Like a favorite, it doesn't count as an edit. */
    @Query("UPDATE recipe SET pinOrder = :order WHERE id = :id")
    suspend fun setPinOrder(id: String, order: Long?)

    @Query("SELECT id FROM recipe WHERE pinOrder IS NOT NULL ORDER BY pinOrder, id")
    suspend fun pinnedIds(): List<String>

    @Query("SELECT MIN(pinOrder) FROM recipe WHERE pinOrder IS NOT NULL")
    suspend fun minPinOrder(): Long?

    @Query("SELECT pinOrder FROM recipe WHERE id = :id")
    suspend fun pinOrder(id: String): Long?

    /** A cover for a recipe that has none (Phase 8.10): 1 when it was set, 0 when the recipe is gone or has one. */
    @Query("UPDATE recipe SET coverImagePath = :path, updatedAt = :now WHERE id = :id AND coverImagePath IS NULL")
    suspend fun setCoverIfNone(id: String, path: String, now: Long): Int

    @Query("UPDATE recipe SET preferredServings = :servings WHERE id = :id")
    suspend fun setPreferredServings(id: String, servings: Double?)

    /** "Loved it" and the rest (LIB-9): null takes it back. Like a favorite, it doesn't count as an edit. */
    @Query("UPDATE recipe SET rating = :rating WHERE id = :id")
    suspend fun setRating(id: String, rating: Rating?)

    @Upsert
    suspend fun upsertSignal(signal: TasteSignalEntity)

    /**
     * The recipes adapted or copied from [id], and when it's one itself ([parent]), the original and its other versions.
     * The original first, then oldest first.
     */
    @Query(
        "SELECT ${LibrarySql.COLUMNS} FROM recipe WHERE isDraft = 0 AND id != :id " +
            "AND (parentRecipeId = :id OR id = :parent OR parentRecipeId = :parent) " +
            "ORDER BY CASE WHEN id = :parent THEN 0 ELSE 1 END, createdAt, id",
    )
    fun observeVersions(id: String, parent: String?): Flow<List<RecipeSummaryRow>>

    @Insert
    suspend fun insertFts(row: RecipeFtsEntity)

    @Query("DELETE FROM recipe_fts WHERE recipeId = :id")
    suspend fun deleteFts(id: String)
}
