package app.forkbook.core.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import app.forkbook.core.model.Rating

/**
 * Whole-table access for backups (Phase 7.2), as Forkcast's `BackupDao`. Only what a backup holds: timers, the AI
 * answer cache and imports still being read are left out (planning/TECHNICAL_DECISIONS.md, 2026-11-02 and 2026-11-05),
 * and the search index is rebuilt from the recipes.
 */
@Suppress("TooManyFunctions") // One read, one write and one clear per table.
@Dao
interface BackupDao {
    @Query("SELECT * FROM recipe") suspend fun recipes(): List<RecipeEntity>

    @Query("SELECT * FROM recipe_ingredient") suspend fun ingredients(): List<IngredientEntity>

    @Query("SELECT * FROM recipe_step") suspend fun steps(): List<StepEntity>

    @Query("SELECT * FROM tag") suspend fun tags(): List<TagEntity>

    @Query("SELECT * FROM recipe_tag") suspend fun recipeTags(): List<RecipeTagEntity>

    @Query("SELECT * FROM food_cache") suspend fun foods(): List<FoodCacheEntity>

    @Query("SELECT * FROM ingredient_match_memory") suspend fun matchMemory(): List<MatchMemoryEntity>

    @Query("SELECT * FROM shopping_item") suspend fun shoppingItems(): List<ShoppingItemEntity>

    @Query("SELECT * FROM shopping_aisle_memory") suspend fun aisleMemory(): List<AisleMemoryEntity>

    @Query("SELECT * FROM shopping_name_rule") suspend fun shoppingNameRules(): List<ShoppingNameRuleEntity>

    @Query("SELECT * FROM ai_profile") suspend fun aiProfiles(): List<AiProfileEntity>

    @Query("SELECT * FROM usage_record") suspend fun usageRecords(): List<UsageRecordEntity>

    @Query("SELECT * FROM taste_signal") suspend fun tasteSignals(): List<TasteSignalEntity>

    @Query("SELECT * FROM taste_rule") suspend fun tasteRules(): List<TasteRuleEntity>

    @Query("SELECT * FROM meal_slot") suspend fun mealSlots(): List<MealSlotEntity>

    @Query("SELECT * FROM fixed_meal") suspend fun fixedMeals(): List<FixedMealEntity>

    @Query("SELECT * FROM plan_cook") suspend fun planCooks(): List<PlanCookEntity>

    @Query("SELECT * FROM plan_entry") suspend fun planEntries(): List<PlanEntryEntity>

    /** Recipes waiting for review in Imports (Phase 8.12); a picture download's entry is never one. */
    @Query("SELECT * FROM import_job WHERE status = 'READY_FOR_REVIEW' AND draftJson IS NOT NULL AND kind != 'PICTURES'")
    suspend fun reviewImports(): List<ImportJobEntity>

    /** Every import's draft, for the pictures they use. */
    @Query("SELECT draftJson FROM import_job WHERE draftJson IS NOT NULL")
    suspend fun importDrafts(): List<String>

    /** An import already on this phone, whatever its state, is never replaced by a backup's copy. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertImports(rows: List<ImportJobEntity>): List<Long>

    /** Cover files the recipes use now, relative to `filesDir`. */
    @Query("SELECT DISTINCT coverImagePath FROM recipe WHERE coverImagePath IS NOT NULL")
    suspend fun coverPaths(): List<String>

    @Upsert suspend fun upsertRecipes(rows: List<RecipeEntity>)

    @Upsert suspend fun upsertIngredients(rows: List<IngredientEntity>)

    @Upsert suspend fun upsertSteps(rows: List<StepEntity>)

    @Upsert suspend fun upsertTags(rows: List<TagEntity>)

    @Upsert suspend fun upsertRecipeTags(rows: List<RecipeTagEntity>)

    /** A snapshot is never replaced, so a restore can't change the nutrition of a recipe already here (rule 12). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertFoods(rows: List<FoodCacheEntity>)

    @Upsert suspend fun upsertMatchMemory(rows: List<MatchMemoryEntity>)

    @Upsert suspend fun upsertShoppingItems(rows: List<ShoppingItemEntity>)

    @Upsert suspend fun upsertAisleMemory(rows: List<AisleMemoryEntity>)

    @Upsert suspend fun upsertShoppingNameRules(rows: List<ShoppingNameRuleEntity>)

    @Upsert suspend fun upsertAiProfiles(rows: List<AiProfileEntity>)

    @Upsert suspend fun upsertUsageRecords(rows: List<UsageRecordEntity>)

    @Upsert suspend fun upsertTasteSignals(rows: List<TasteSignalEntity>)

    @Upsert suspend fun upsertTasteRules(rows: List<TasteRuleEntity>)

    @Upsert suspend fun upsertMealSlots(rows: List<MealSlotEntity>)

    @Upsert suspend fun upsertFixedMeals(rows: List<FixedMealEntity>)

    @Upsert suspend fun upsertPlanCooks(rows: List<PlanCookEntity>)

    @Upsert suspend fun upsertPlanEntries(rows: List<PlanEntryEntity>)

    @Query("UPDATE recipe SET rating = :rating WHERE id = :id") suspend fun setRating(id: String, rating: Rating?)

    @Insert suspend fun insertFts(rows: List<RecipeFtsEntity>)

    @Query("DELETE FROM recipe_fts WHERE recipeId IN (:ids)") suspend fun deleteFts(ids: List<String>)

    /** A recipe's lines, steps and tags, before a newer copy of it is written. */
    @Query("DELETE FROM recipe_ingredient WHERE recipeId IN (:ids)") suspend fun deleteIngredientsOf(ids: List<String>)

    @Query("DELETE FROM recipe_step WHERE recipeId IN (:ids)") suspend fun deleteStepsOf(ids: List<String>)

    @Query("DELETE FROM recipe_tag WHERE recipeId IN (:ids)") suspend fun deleteRecipeTagsOf(ids: List<String>)

    @Query("DELETE FROM tag WHERE id NOT IN (SELECT tagId FROM recipe_tag)") suspend fun deleteUnusedTags()

    @Query("DELETE FROM recipe") suspend fun clearRecipes()

    @Query("DELETE FROM tag") suspend fun clearTags()

    @Query("DELETE FROM recipe_fts") suspend fun clearFts()

    @Query("DELETE FROM food_cache") suspend fun clearFoods()

    @Query("DELETE FROM ingredient_match_memory") suspend fun clearMatchMemory()

    @Query("DELETE FROM shopping_item") suspend fun clearShoppingItems()

    @Query("DELETE FROM shopping_aisle_memory") suspend fun clearAisleMemory()

    @Query("DELETE FROM shopping_name_rule") suspend fun clearShoppingNameRules()

    @Query("DELETE FROM ai_profile") suspend fun clearAiProfiles()

    @Query("DELETE FROM usage_record") suspend fun clearUsageRecords()

    @Query("DELETE FROM taste_signal") suspend fun clearTasteSignals()

    @Query("DELETE FROM taste_rule") suspend fun clearTasteRules()

    @Query("DELETE FROM meal_slot") suspend fun clearMealSlots()

    @Query("DELETE FROM fixed_meal") suspend fun clearFixedMeals()

    @Query("DELETE FROM plan_cook") suspend fun clearPlanCooks()

    @Query("DELETE FROM plan_entry") suspend fun clearPlanEntries()

    /** Everything a backup holds. Lines, steps and tag links go with their recipes (foreign keys cascade). */
    @Transaction
    suspend fun clearAll() {
        clearRecipes()
        clearTags()
        clearFts()
        clearFoods()
        clearMatchMemory()
        clearShoppingItems()
        clearAisleMemory()
        clearShoppingNameRules()
        clearAiProfiles()
        clearUsageRecords()
        clearTasteSignals()
        clearTasteRules()
        clearMealSlots()
        clearFixedMeals()
        clearPlanCooks()
        clearPlanEntries()
    }
}
