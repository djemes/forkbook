package app.forkbook.core.domain.plan

import app.forkbook.core.model.CookState
import app.forkbook.core.model.MealStorage
import app.forkbook.core.model.PlanEntryState
import app.forkbook.core.model.PlannedCook
import app.forkbook.core.model.PlannedMeal
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.floor

/** Planned servings of one cook that wait in the fridge and in the freezer. */
data class Stored(val fridge: Double = 0.0, val freezer: Double = 0.0)

/**
 * Cooking ahead (PLAN-12 to PLAN-14): where a serving waits until its day, and how a cook spreads over several. The days
 * are general guidance from food agencies (leftovers keep three to four days in the fridge), never a promise about food.
 */
object MealPrep {

    /** Eaten this many days after cooking or sooner, a serving waits in the fridge; later, in the freezer. */
    const val FRIDGE_DAYS = 3L

    /** The longest the guidance gives the fridge. Past it, choosing Fridge gets a note. */
    const val FRIDGE_MAX_DAYS = 4L

    /** Where a meal [date] waits when it's cooked on [cooked]. Null on the day itself: it waits nowhere. */
    fun automatic(cooked: LocalDate, date: LocalDate): MealStorage? = when {
        date <= cooked -> null
        date <= cooked.plusDays(FRIDGE_DAYS) -> MealStorage.FRIDGE
        else -> MealStorage.FREEZER
    }

    /** Where [meal] waits: what the user chose, or [automatic]. */
    fun storage(meal: PlannedMeal): MealStorage? {
        val cook = meal.cook ?: return null
        return automatic(cook.date, meal.date)?.let { meal.storage ?: it }
    }

    /** In the fridge longer than the guidance says. */
    fun tooLong(meal: PlannedMeal): Boolean {
        val cook = meal.cook ?: return false
        return storage(meal) == MealStorage.FRIDGE && ChronoUnit.DAYS.between(cook.date, meal.date) > FRIDGE_MAX_DAYS
    }

    /** How [cook]'s planned servings are put away. What isn't planned for a day is in neither. */
    fun stored(cook: PlannedCook, meals: List<PlannedMeal>): Stored {
        val waiting = meals.filter { it.cook?.id == cook.id && it.state == PlanEntryState.PLANNED }.groupBy(::storage)
        return Stored(waiting[MealStorage.FRIDGE].orEmpty().sumOf { it.servings }, waiting[MealStorage.FREEZER].orEmpty().sumOf { it.servings })
    }

    /** How many days one serving each of [servings] can cover. */
    fun daysFor(servings: Double): Int = floor(servings + ROUNDING).toInt()

    /**
     * Days to suggest for [count] servings of a cook on [cooked]: the next ones, from [days], whose meal is still [open].
     * With none open, nothing is suggested.
     */
    fun suggest(cooked: LocalDate, days: List<LocalDate>, count: Int, open: (LocalDate) -> Boolean): List<LocalDate> =
        days.filter { it > cooked && open(it) }.take(count.coerceAtLeast(0))

    /** Cooks planned for [date] that make more than that day eats: what a prep day is for. */
    fun toPrepare(date: LocalDate, cooks: List<PlannedCook>, meals: List<PlannedMeal>): List<PlannedCook> = cooks.filter { cook ->
        val eaten = meals.filter { it.cook?.id == cook.id && it.date == date && it.state == PlanEntryState.PLANNED }.sumOf { it.servings }
        cook.date == date && cook.state == CookState.PLANNED && cook.servings - eaten >= Leftovers.SMALLEST
    }

    /** Meals of [date] that come out of the freezer: to move to the fridge the evening before. */
    fun fromFreezer(date: LocalDate, meals: List<PlannedMeal>): List<PlannedMeal> = meals
        .filter { it.date == date && it.state == PlanEntryState.PLANNED && it.cook?.state != CookState.SKIPPED && storage(it) == MealStorage.FREEZER }
        .sortedWith(compareBy({ it.meal.ordinal }, { it.position }))

    private const val ROUNDING = 1e-6
}
