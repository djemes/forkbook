package app.forkbook.core.domain.plan

import kotlin.math.ceil
import kotlin.math.floor

/**
 * The two steppers of a planned meal (PLAN-4): [mine] in quarters, and [cooked] in whole servings. [taken] is what the
 * cook's other meals and the servings marked gone already use, so [cooked] never goes below what's planned.
 */
data class ServingSteps(
    val cooked: Double,
    val mine: Double,
    val taken: Double = 0.0,
    /** Servings can still be added to the cook: it isn't made yet, and this is the meal it's made for. */
    val canCookMore: Boolean = true,
) {
    val left: Double get() = (cooked - mine - taken).coerceAtLeast(0.0)

    private val needed get() = mine + taken

    val canMineLess: Boolean get() = mine - QUARTER >= QUARTER
    val canMineMore: Boolean get() = mine + QUARTER <= MOST_MINE && (canCookMore || left >= QUARTER)
    val canCookedLess: Boolean get() = canCookMore && ceil(cooked) - 1 >= needed && ceil(cooked) - 1 >= 1
    val canCookedMore: Boolean get() = canCookMore && floor(cooked) + 1 <= MOST_COOKED

    fun mineLess() = if (canMineLess) withMine(mine - QUARTER) else this

    fun mineMore() = if (canMineMore) withMine(mine + QUARTER) else this

    fun cookedLess() = if (canCookedLess) copy(cooked = ceil(cooked) - 1) else this

    fun cookedMore() = if (canCookedMore) copy(cooked = floor(cooked) + 1) else this

    /** Cooking only for this meal, what's cooked follows it; otherwise the leftovers give and take. */
    private fun withMine(to: Double): ServingSteps {
        val alone = canCookMore && taken == 0.0 && cooked == mine
        return copy(mine = to, cooked = if (alone) to else maxOf(cooked, to + taken))
    }

    private companion object {
        const val QUARTER = 0.25
        const val MOST_MINE = 10.0
        const val MOST_COOKED = 50.0
    }
}
