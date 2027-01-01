package app.forkbook.core.domain.plan

import app.forkbook.core.model.CookState
import app.forkbook.core.model.PlannedCook
import java.time.LocalDate

/** A cook as the shopping list knows it. [shoppedServings] is what the list was last told; null when it never was. */
data class ShoppedCook(val cook: PlannedCook, val shoppedServings: Double?)

/** What the shopping list holds for one cook: its title there, and whether anything of it is still to buy. */
data class CookOnList(val cookId: String, val title: String, val anyUnticked: Boolean)

/** How the plan and the shopping list differ (PLAN-7): "Your plan changed". */
data class PlanShoppingChanges(
    /** Planned in a week whose other recipes are on the list. */
    val add: List<PlannedCook> = emptyList(),
    /** On the list at other servings. */
    val resize: List<PlannedCook> = emptyList(),
    /** No longer planned, with something still to buy. */
    val remove: List<CookOnList> = emptyList(),
) {
    val isEmpty: Boolean get() = add.isEmpty() && resize.isEmpty() && remove.isEmpty()
}

object PlanShopping {

    /** Cooks still to shop for from [from] to [to]: planned, with their recipe, and not on the list yet. */
    fun toAdd(cooks: List<ShoppedCook>, today: LocalDate, from: LocalDate, to: LocalDate): List<PlannedCook> =
        cooks.filter { it.shoppedServings == null && it.cook.isAhead(today) && it.cook.date in from..to && it.cook.recipe != null }.map { it.cook }

    /** [weekStart] gives the first day of a date's week, as the plan shows weeks. */
    fun changes(cooks: List<ShoppedCook>, onList: List<CookOnList>, today: LocalDate, weekStart: (LocalDate) -> LocalDate): PlanShoppingChanges {
        val listed = onList.map { it.cookId }.toSet()
        val shoppedWeeks = cooks.filter { it.cook.id in listed }.map { weekStart(it.cook.date) }.toSet()
        val stillPlanned = cooks.filter { it.cook.state != CookState.SKIPPED }.map { it.cook.id }.toSet()
        return PlanShoppingChanges(
            add = cooks.filter { it.shoppedServings == null && it.cook.isAhead(today) && it.cook.recipe != null && weekStart(it.cook.date) in shoppedWeeks }.map { it.cook },
            resize = cooks.filter { it.cook.id in listed && it.cook.isAhead(today) && it.cook.recipe != null && it.shoppedServings != null && it.shoppedServings != it.cook.servings }.map { it.cook },
            remove = onList.filter { it.cookId !in stillPlanned && it.anyUnticked },
        )
    }

    private fun PlannedCook.isAhead(today: LocalDate) = state == CookState.PLANNED && date >= today
}
