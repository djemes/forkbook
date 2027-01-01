package app.forkbook.core.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

/**
 * All meal plan SQL. Dates compare as text, which is their order. Nothing here is observed by itself: a plan is read
 * whole, in one transaction, whenever one of its tables changes (`PlanRepository.observe`).
 */
@Suppress("TooManyFunctions") // Four small tables, a function per thing asked of them.
@Dao
interface PlanDao {
    @Query("SELECT * FROM meal_slot")
    suspend fun slots(): List<MealSlotEntity>

    @Upsert
    suspend fun upsertSlots(rows: List<MealSlotEntity>)

    @Query("SELECT * FROM fixed_meal ORDER BY createdAt, id")
    suspend fun fixed(): List<FixedMealEntity>

    @Upsert
    suspend fun upsertFixed(row: FixedMealEntity)

    @Query("DELETE FROM fixed_meal WHERE id = :id")
    suspend fun deleteFixed(id: String)

    /** Cooks from [from] on, and older ones a meal from [from] on still eats from. */
    @Query(
        "SELECT * FROM plan_cook WHERE date >= :from OR id IN (SELECT cookId FROM plan_entry WHERE date >= :from AND cookId IS NOT NULL) " +
            "ORDER BY date, createdAt, id",
    )
    suspend fun cooksFrom(from: String): List<PlanCookEntity>

    /** Meals from [from] on, and every other one of those cooks, so what's left of each can be counted. */
    @Query(
        "SELECT * FROM plan_entry WHERE date >= :from OR cookId IN (SELECT id FROM plan_cook WHERE date >= :from OR " +
            "id IN (SELECT cookId FROM plan_entry WHERE date >= :from AND cookId IS NOT NULL)) ORDER BY date, position, id",
    )
    suspend fun entriesFrom(from: String): List<PlanEntryEntity>

    /** The recipes cooks are made from, as the Library lists them. */
    @Query("SELECT ${LibrarySql.COLUMNS} FROM recipe WHERE id IN (SELECT recipeId FROM plan_cook)")
    suspend fun recipes(): List<RecipeSummaryRow>

    /** Of those, the ones with an amount an AI estimated: their numbers carry "≈". */
    @Query("SELECT DISTINCT recipeId FROM recipe_ingredient WHERE gramsSource = 'AI_ESTIMATE' AND recipeId IN (SELECT recipeId FROM plan_cook)")
    suspend fun estimatedRecipes(): List<String>

    @Query("SELECT * FROM plan_cook")
    suspend fun cooks(): List<PlanCookEntity>

    @Query("SELECT * FROM plan_entry")
    suspend fun entries(): List<PlanEntryEntity>

    @Query("SELECT * FROM plan_cook WHERE id = :id")
    suspend fun cook(id: String): PlanCookEntity?

    @Query("SELECT * FROM plan_entry WHERE id = :id")
    suspend fun entry(id: String): PlanEntryEntity?

    @Query("SELECT * FROM plan_entry WHERE cookId = :cookId ORDER BY date, position, id")
    suspend fun entriesOf(cookId: String): List<PlanEntryEntity>

    @Query("SELECT COALESCE(MAX(position), 0) FROM plan_entry")
    suspend fun lastPosition(): Long

    /** Cooked, or from before [today], and still following their recipe. */
    @Query("SELECT * FROM plan_cook WHERE nutritionJson IS NULL AND (state = 'COOKED' OR date < :today)")
    suspend fun unsettled(today: String): List<PlanCookEntity>

    @Query("SELECT * FROM plan_cook WHERE recipeId = :recipeId AND date = :date AND state = 'PLANNED' ORDER BY createdAt, id LIMIT 1")
    suspend fun plannedOn(recipeId: String, date: String): PlanCookEntity?

    @Upsert
    suspend fun upsertCooks(rows: List<PlanCookEntity>)

    @Upsert
    suspend fun upsertEntries(rows: List<PlanEntryEntity>)

    @Query("DELETE FROM plan_cook WHERE id IN (:ids)")
    suspend fun deleteCooks(ids: List<String>)

    @Query("DELETE FROM plan_entry WHERE id IN (:ids)")
    suspend fun deleteEntries(ids: List<String>)

    @Query("UPDATE plan_cook SET shoppedServings = :servings, updatedAt = :now WHERE id = :id")
    suspend fun setShopped(id: String, servings: Double?, now: Long)
}
