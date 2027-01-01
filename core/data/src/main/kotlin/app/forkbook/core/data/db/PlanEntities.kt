package app.forkbook.core.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import app.forkbook.core.model.CookState
import app.forkbook.core.model.MealKind
import app.forkbook.core.model.MealStorage
import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.PlanEntryKind
import app.forkbook.core.model.PlanEntryState
import kotlinx.serialization.Serializable

// Meal planning (v16, Phase 10.2). Days are ISO local dates ("2027-01-06"): a planned Wednesday stays one in another
// time zone. An entry already holds what a food log needs (an ID, a local date, the meal's kind, servings, and the same
// nutrient names per serving), so Forkcast can be connected later without changing these tables.

/** A meal of the day the user changed in Settings; one without a row is as [app.forkbook.core.model.MealSlot.default] says. */
@Serializable
@Entity(tableName = "meal_slot")
data class MealSlotEntity(
    @PrimaryKey val kind: MealKind,
    /** A bit per weekday, Monday first ([app.forkbook.core.model.WeekDays]). */
    val plannedDays: Int,
    val weight: Int,
    val updatedAt: Long,
)

/** A meal that's counted and not planned, like lunch at work. Its days are worked out, not stored one by one. */
@Serializable
@Entity(tableName = "fixed_meal")
data class FixedMealEntity(
    @PrimaryKey val id: String,
    val name: String,
    val meal: MealKind,
    val days: Int,
    val kcal: Double,
    val proteinG: Double?,
    val carbsG: Double?,
    val fatG: Double?,
    val createdAt: Long,
    val updatedAt: Long,
)

/**
 * One time a recipe is made, [servings] of it. Its numbers follow the recipe until it's cooked or its day has passed;
 * then every nutrient per serving is kept in [nutritionJson] (`CookNutrition`), and editing the recipe changes nothing
 * here. [recipeId] has no foreign key: a deleted recipe leaves its title and numbers.
 */
@Serializable
@Entity(tableName = "plan_cook", indices = [Index("date"), Index("recipeId")])
data class PlanCookEntity(
    @PrimaryKey val id: String,
    val recipeId: String,
    val recipeTitle: String,
    val date: String,
    val servings: Double,
    /** Servings shared or thrown away: leftovers that are gone without being anyone's planned meal. */
    val goneServings: Double,
    val state: CookState,
    val cookedAt: Long?,
    val nutritionJson: String?,
    val nutritionStatus: NutritionStatus?,
    /** The servings the shopping list was last told about; null when it never was. */
    val shoppedServings: Double?,
    val createdAt: Long,
    val updatedAt: Long,
)

/**
 * One planned meal. COOK takes [servings] from [cookId]. FIXED is a fixed meal on a day that has passed, or on one where
 * the user changed it. OUT is eating out, with [kcal] when it was typed.
 */
@Serializable
@Entity(tableName = "plan_entry", indices = [Index("date"), Index("cookId")])
data class PlanEntryEntity(
    @PrimaryKey val id: String,
    val date: String,
    val meal: MealKind,
    val position: Long,
    val kind: PlanEntryKind,
    val cookId: String?,
    val fixedMealId: String?,
    val title: String,
    val servings: Double,
    val kcal: Double?,
    val proteinG: Double?,
    val carbsG: Double?,
    val fatG: Double?,
    /** Fridge or freezer, when the user chose (Phase 10.3); null is worked out. */
    @ColumnInfo(defaultValue = "NULL") val storage: MealStorage? = null,
    val state: PlanEntryState,
    val createdAt: Long,
    val updatedAt: Long,
)

/** Plan enums (v16), stored by name. An unknown one reads as the one that changes least. */
class PlanConverters {
    @TypeConverter fun fromMeal(value: MealKind): String = value.name

    @TypeConverter fun toMeal(value: String): MealKind = MealKind.entries.firstOrNull { it.name == value } ?: MealKind.SNACK

    @TypeConverter fun fromCookState(value: CookState): String = value.name

    @TypeConverter fun toCookState(value: String): CookState = CookState.entries.firstOrNull { it.name == value } ?: CookState.PLANNED

    @TypeConverter fun fromKind(value: PlanEntryKind): String = value.name

    @TypeConverter fun toKind(value: String): PlanEntryKind = PlanEntryKind.entries.firstOrNull { it.name == value } ?: PlanEntryKind.OUT

    @TypeConverter fun fromEntryState(value: PlanEntryState): String = value.name

    @TypeConverter fun toEntryState(value: String): PlanEntryState = PlanEntryState.entries.firstOrNull { it.name == value } ?: PlanEntryState.PLANNED

    @TypeConverter fun fromStorage(value: MealStorage?): String? = value?.name

    @TypeConverter fun toStorage(value: String?): MealStorage? = MealStorage.entries.firstOrNull { it.name == value }
}
