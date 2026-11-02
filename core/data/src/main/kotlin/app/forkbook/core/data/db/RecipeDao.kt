package app.forkbook.core.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteQuery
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

    @Query("SELECT DISTINCT cuisine FROM recipe WHERE cuisine IS NOT NULL AND isDraft = 0")
    fun observeCuisines(): Flow<List<String>>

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

    @Query("UPDATE recipe SET preferredServings = :servings WHERE id = :id")
    suspend fun setPreferredServings(id: String, servings: Double?)

    @Insert
    suspend fun insertFts(row: RecipeFtsEntity)

    @Query("DELETE FROM recipe_fts WHERE recipeId = :id")
    suspend fun deleteFts(id: String)
}
