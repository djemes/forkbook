package app.forkbook.core.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import app.forkbook.core.model.NutritionStatus

/** Food snapshots, match memory and the recipe nutrition summary (Phase 2). Kept apart from [RecipeDao]. */
@Dao
interface NutritionDao {

    /** A snapshot is written once and never replaced, so nutrition doesn't change under saved recipes. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertFood(food: FoodCacheEntity)

    @Query("SELECT * FROM food_cache WHERE id IN (:ids)")
    suspend fun foods(ids: List<String>): List<FoodCacheEntity>

    @Query("SELECT * FROM food_cache WHERE id = :id")
    suspend fun food(id: String): FoodCacheEntity?

    /** Removes snapshots no ingredient uses any more. */
    @Query("DELETE FROM food_cache WHERE id NOT IN (SELECT foodId FROM recipe_ingredient WHERE foodId IS NOT NULL) AND id NOT IN (SELECT foodId FROM ingredient_match_memory)")
    suspend fun deleteUnusedFoods()

    @Query("SELECT foodId FROM ingredient_match_memory WHERE `key` = :key")
    suspend fun remembered(key: String): String?

    @Upsert
    suspend fun remember(memory: MatchMemoryEntity)

    @Query("UPDATE recipe SET kcalPerServing = :kcal, proteinGPerServing = :protein, nutritionStatus = :status WHERE id = :id")
    suspend fun setSummary(id: String, kcal: Double?, protein: Double?, status: NutritionStatus)

    @Query("UPDATE recipe SET carbsGPerServing = :carbs, fatGPerServing = :fat WHERE id = :id")
    suspend fun setCarbsAndFat(id: String, carbs: Double?, fat: Double?)

    /** Recipes calculated before v9 (Phase 6.1), which stored no carbs or fat. */
    @Query("SELECT id FROM recipe WHERE nutritionStatus IN ('CALCULATED', 'PARTIAL') AND carbsGPerServing IS NULL AND fatGPerServing IS NULL")
    suspend fun withoutCarbsAndFat(): List<String>

    /** Recipes never calculated (saved before v2). */
    @Query("SELECT id FROM recipe WHERE nutritionStatus IS NULL")
    suspend fun uncalculated(): List<String>
}
