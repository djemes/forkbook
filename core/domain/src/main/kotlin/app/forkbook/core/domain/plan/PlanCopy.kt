package app.forkbook.core.domain.plan

import app.forkbook.core.model.CookState
import app.forkbook.core.model.PlanEntryKind
import app.forkbook.core.model.PlanEntryState
import app.forkbook.core.model.PlannedCook
import app.forkbook.core.model.PlannedMeal
import java.time.LocalDate

/** "Copy last week" (PLAN-6): the meals of one week, seven days later. */
object PlanCopy {

    /** [cooks] and [meals] with new IDs and dates; each meal's cook is the copied one. */
    data class Copy(val cooks: List<PlannedCook>, val meals: List<PlannedMeal>)

    /**
     * What to copy from [from]'s week into the next: recipes that still exist, with their leftovers, and eating out. A
     * meal the next week already has ([taken]), a day that has passed, a skipped meal and a fixed meal stay out, and so
     * do leftovers of something cooked before [from].
     */
    fun week(from: LocalDate, today: LocalDate, cooks: List<PlannedCook>, meals: List<PlannedMeal>, taken: List<PlannedMeal>, newId: () -> String): Copy {
        val week = from..from.plusDays(PlanMath.DAYS_IN_WEEK - 1)
        val full = taken.map { it.date to it.meal }.toSet()
        fun fits(meal: PlannedMeal): Boolean {
            val date = meal.date.plusDays(PlanMath.DAYS_IN_WEEK)
            return meal.date in week && meal.state == PlanEntryState.PLANNED && date >= today && (date to meal.meal) !in full
        }
        val copied = cooks.filter { it.date in week && it.recipe != null && it.state != CookState.SKIPPED && it.date.plusDays(PlanMath.DAYS_IN_WEEK) >= today }
            .filter { cook -> meals.any { it.cook?.id == cook.id && fits(it) } }
            .associate { it.id to it.copy(id = newId(), date = it.date.plusDays(PlanMath.DAYS_IN_WEEK), goneServings = 0.0, state = CookState.PLANNED) }
        val moved = meals.filter(::fits).mapNotNull { meal ->
            val next = meal.copy(id = newId(), date = meal.date.plusDays(PlanMath.DAYS_IN_WEEK))
            when (meal.kind) {
                PlanEntryKind.COOK -> copied[meal.cook?.id]?.let { next.copy(cook = it) }
                PlanEntryKind.OUT -> next
                PlanEntryKind.FIXED -> null
            }
        }
        return Copy(copied.values.toList(), moved)
    }
}
