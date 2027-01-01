package app.forkbook.core.domain.plan

import app.forkbook.core.model.CookState
import app.forkbook.core.model.PlanEntryState
import app.forkbook.core.model.PlannedCook
import app.forkbook.core.model.PlannedMeal
import java.time.LocalDate

/** Servings cooked and not planned for a meal (PLAN-4). */
data class Leftover(val cook: PlannedCook, val servings: Double)

object Leftovers {

    /** A cook older than this many days before the week no longer offers its leftovers. */
    const val LOOK_BACK_DAYS = 7L

    /** What [cook] has left: servings made, less the ones planned for meals and the ones marked gone. Never below 0. A skipped meal leaves its servings. */
    fun of(cook: PlannedCook, meals: List<PlannedMeal>): Double =
        (cook.servings - cook.goneServings - meals.filter { it.cook?.id == cook.id && it.state == PlanEntryState.PLANNED }.sumOf { it.servings }).coerceAtLeast(0.0)

    /** Every cook with servings left, first cooked first. */
    fun list(cooks: List<PlannedCook>, meals: List<PlannedMeal>): List<Leftover> = cooks
        .filter { it.state != CookState.SKIPPED }
        .map { Leftover(it, of(it, meals)) }
        .filter { it.servings >= SMALLEST }
        .sortedWith(compareBy({ it.cook.date }, { it.cook.title }))

    /** Leftovers a meal on [date] can use: cooked that day or before. */
    fun on(date: LocalDate, leftovers: List<Leftover>): List<Leftover> = leftovers.filter { it.cook.date <= date }

    /** The meal a cook was made for: the first one on its own day. The others eat what's left. */
    fun isFirst(meal: PlannedMeal, meals: List<PlannedMeal>): Boolean {
        val cook = meal.cook ?: return true
        if (meal.date != cook.date) return false
        return meals.filter { it.cook?.id == cook.id && it.date == cook.date }.minWithOrNull(compareBy({ it.meal.ordinal }, { it.position }, { it.id }))?.id == meal.id
    }

    /** Meals that would come before their food is cooked if [cook] moved to [date]. */
    fun before(date: LocalDate, cook: PlannedCook, meals: List<PlannedMeal>, moving: String): List<PlannedMeal> =
        meals.filter { it.cook?.id == cook.id && it.id != moving && it.date < date }

    /** A quarter of a serving: the smallest step a meal can take. */
    const val SMALLEST = 0.25
}
