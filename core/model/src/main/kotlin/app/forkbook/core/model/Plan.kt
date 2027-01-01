package app.forkbook.core.model

import java.time.DayOfWeek
import java.time.LocalDate

/**
 * The meals of a day (PLAN-1). Stored by enum name, so never rename an entry; add new ones at the end. Forkcast's meals
 * have names and IDs of their own, so a plan and a log match by kind.
 */
enum class MealKind { BREAKFAST, LUNCH, DINNER, SNACK }

/** Days of the week as bits, Monday first: how the database and a backup hold them. */
@JvmInline
value class WeekDays(val bits: Int) {
    operator fun contains(day: DayOfWeek): Boolean = bits and bit(day) != 0

    fun with(day: DayOfWeek, on: Boolean): WeekDays = WeekDays(if (on) bits or bit(day) else bits and bit(day).inv())

    val isEmpty: Boolean get() = bits and ALL_BITS == 0

    val days: List<DayOfWeek> get() = DayOfWeek.entries.filter { it in this }

    companion object {
        private const val ALL_BITS = 0b1111111
        val NONE = WeekDays(0)
        val ALL = WeekDays(ALL_BITS)
        val WORKDAYS = WeekDays(0b0011111)

        private fun bit(day: DayOfWeek) = 1 shl (day.value - 1)
    }
}

/** One meal of the day and the days it's planned on. [weight] is its share of the daily budget, out of every meal's. */
data class MealSlot(val kind: MealKind, val plannedDays: WeekDays, val weight: Int) {
    companion object {
        /** Until the user says otherwise: dinner, every day. */
        fun default(kind: MealKind) = MealSlot(kind, if (kind == MealKind.DINNER) WeekDays.ALL else WeekDays.NONE, defaultWeight(kind))

        fun defaults(): List<MealSlot> = MealKind.entries.map(::default)

        private fun defaultWeight(kind: MealKind): Int = when (kind) {
            MealKind.BREAKFAST -> 25
            MealKind.LUNCH -> 30
            MealKind.DINNER -> 35
            MealKind.SNACK -> 10
        }
    }
}

/** A meal Forkbook doesn't plan but counts: "Work lunch", Monday to Friday, about 700 kcal. Always shown with "≈". */
data class FixedMeal(
    val id: String,
    val name: String,
    val meal: MealKind,
    val days: WeekDays,
    val kcal: Double,
    val proteinG: Double? = null,
    val carbsG: Double? = null,
    val fatG: Double? = null,
)

/** Where a planned cook is. Stored by enum name. */
enum class CookState { PLANNED, COOKED, SKIPPED }

/** What a planned meal is: a serving of a cook, a fixed meal on one day, or eating out. Stored by enum name. */
enum class PlanEntryKind { COOK, FIXED, OUT }

/** Whether a planned meal is still on. Stored by enum name. */
enum class PlanEntryState { PLANNED, SKIPPED }

/** Where a planned serving waits for its day. Stored by enum name. */
enum class MealStorage { FRIDGE, FREEZER }

/** One serving's numbers, as a plan uses them. A null number isn't known, which is never the same as 0 (NUT-5). */
data class MealNumbers(
    val kcal: Double?,
    val proteinG: Double? = null,
    val carbsG: Double? = null,
    val fatG: Double? = null,
    val status: NutritionStatus = NutritionStatus.CALCULATED,
    /** Part of it is an estimate: an AI's amount for an ingredient, or a typed number. Shown with "≈". */
    val estimated: Boolean = false,
) {
    operator fun times(servings: Double) =
        copy(kcal = kcal?.times(servings), proteinG = proteinG?.times(servings), carbsG = carbsG?.times(servings), fatG = fatG?.times(servings))

    companion object {
        val Unknown = MealNumbers(null, status = NutritionStatus.UNAVAILABLE)
    }
}

/**
 * One time a recipe is made (PLAN-4): [servings] are what's cooked, and planned meals take servings from it.
 * [recipe] is null once the recipe is deleted; the title stays. [goneServings] were shared or thrown away.
 */
data class PlannedCook(
    val id: String,
    val recipeId: String?,
    val title: String,
    val date: LocalDate,
    val servings: Double,
    val goneServings: Double = 0.0,
    val state: CookState = CookState.PLANNED,
    /** Per serving: the recipe's while it's planned, and kept as they were once it's cooked or its day has passed. */
    val numbers: MealNumbers = MealNumbers.Unknown,
    val recipe: RecipeSummary? = null,
)

/** One planned meal: a day, a meal and how much of it is the user's. */
data class PlannedMeal(
    val id: String,
    val date: LocalDate,
    val meal: MealKind,
    val kind: PlanEntryKind,
    val title: String,
    val servings: Double = 1.0,
    val state: PlanEntryState = PlanEntryState.PLANNED,
    val cook: PlannedCook? = null,
    val fixedMealId: String? = null,
    /** Typed for eating out, or the fixed meal's. */
    val typed: MealNumbers? = null,
    val position: Long = 0,
    /** Fridge or freezer, when the user chose; null is worked out from the days (`MealPrep`). */
    val storage: MealStorage? = null,
) {
    /** What it adds to the user's day. */
    val numbers: MealNumbers
        get() = when (kind) {
            PlanEntryKind.COOK -> (cook?.numbers ?: MealNumbers.Unknown) * servings
            PlanEntryKind.FIXED, PlanEntryKind.OUT -> typed ?: MealNumbers.Unknown
        }
}
