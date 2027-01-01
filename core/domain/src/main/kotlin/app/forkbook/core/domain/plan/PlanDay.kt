package app.forkbook.core.domain.plan

import app.forkbook.core.model.FixedMeal
import app.forkbook.core.model.MealKind
import app.forkbook.core.model.MealNumbers
import app.forkbook.core.model.MealSlot
import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.PlanEntryKind
import app.forkbook.core.model.PlanEntryState
import app.forkbook.core.model.PlannedCook
import app.forkbook.core.model.PlannedMeal
import java.time.LocalDate
import kotlin.math.floor

/** How far a day's total can be trusted: the weakest number in it says. */
enum class TotalKind {
    EXACT,

    /** "≈": a fixed meal, eating out or an estimated amount is in it. */
    ESTIMATE,

    /** "at least": a recipe with ingredients that aren't counted is in it. */
    AT_LEAST,
}

/** A day's planned meals added up (PLAN-5). [kcal] is null when nothing planned has a number. */
data class DayTotal(
    val kcal: Double?,
    val proteinG: Double?,
    val carbsG: Double?,
    val fatG: Double?,
    val kind: TotalKind,
    /** The same for [proteinG]: also a lower bound when a meal with calories has no protein number. */
    val proteinKind: TotalKind,
    /** Meals the total leaves out: not planned, or planned with no number. Named on the day, so it isn't read as a full one. */
    val notCounted: List<MealKind>,
)

/** One day of the plan. */
data class PlanDay(
    val date: LocalDate,
    /** By meal, then in the order they were added. */
    val meals: List<PlannedMeal>,
    /** Planned on this day's setting and still empty. */
    val open: List<MealKind>,
    /** Cooked on this day with no meal of its own on it: a batch for other days. */
    val batches: List<PlannedCook>,
    val total: DayTotal,
)

/** The daily budget and protein (both optional), in kcal and grams. */
data class DayBudget(val kcal: Double? = null, val proteinG: Double? = null)

/** What one open meal can come to: at most [kcalMax], at least [proteinMinG]. */
data class MealRoom(val kcalMax: Double?, val proteinMinG: Double?) {
    /** Down to the nearest 10 kcal and 5 g: a share of a day isn't known to the gram, and 41 g shouldn't miss "42 g". */
    fun rounded() = MealRoom(kcalMax?.let { floor(it / KCAL_STEP) * KCAL_STEP }, proteinMinG?.let { floor(it / PROTEIN_STEP) * PROTEIN_STEP })

    private companion object {
        const val KCAL_STEP = 10.0
        const val PROTEIN_STEP = 5.0
    }
}

/** The plan's arithmetic (PLAN-3 to PLAN-5). Nutrition never comes from anywhere but the recipes and the user's own numbers. */
object PlanMath {

    /** A main meal smaller than this isn't worth planning: the fixed meals leave too little room. */
    const val SMALL_MEAL_KCAL = 300.0

    /**
     * The days from [start], [count] of them. A fixed meal shows on its days from [today] on without being stored; for a
     * day that has passed, or one the user changed, the stored meal is what counts ([settledFixed] does the storing).
     */
    fun days(
        start: LocalDate,
        count: Int,
        today: LocalDate,
        slots: List<MealSlot>,
        fixed: List<FixedMeal>,
        meals: List<PlannedMeal>,
        cooks: List<PlannedCook>,
    ): List<PlanDay> = (0 until count).map { offset ->
        val date = start.plusDays(offset.toLong())
        val stored = meals.filter { it.date == date }
        val all = (stored + if (date < today) emptyList() else fixedOn(date, fixed, stored))
            .sortedWith(compareBy({ it.meal.ordinal }, { it.position }, { it.id }))
        val own = stored.mapNotNull { it.cook?.id }.toSet()
        PlanDay(
            date = date,
            meals = all,
            open = slots.filter { date.dayOfWeek in it.plannedDays && all.none { meal -> meal.meal == it.kind } }.map { it.kind }.sorted(),
            batches = cooks.filter { it.date == date && it.id !in own },
            total = total(all),
        )
    }

    /** The fixed meals of [date] that [stored] doesn't already hold, changed or taken off that day. */
    fun fixedOn(date: LocalDate, fixed: List<FixedMeal>, stored: List<PlannedMeal>): List<PlannedMeal> {
        val known = stored.mapNotNull { it.fixedMealId }.toSet()
        return fixed.filter { date.dayOfWeek in it.days && it.id !in known }.map { it.on(date) }
    }

    fun total(meals: List<PlannedMeal>): DayTotal {
        val eaten = meals.filter { it.state == PlanEntryState.PLANNED }
        val numbers = eaten.map { it.numbers }
        val counted = numbers.filter { it.kcal != null }
        val withNumbers = eaten.filter { it.numbers.kcal != null }.map { it.meal }.toSet()
        return DayTotal(
            kcal = counted.sum { it.kcal },
            proteinG = counted.sum { it.proteinG },
            carbsG = counted.sum { it.carbsG },
            fatG = counted.sum { it.fatG },
            kind = kindOf(counted),
            proteinKind = if (counted.any { it.proteinG == null }) TotalKind.AT_LEAST else kindOf(counted),
            notCounted = MealKind.entries.filter { kind -> kind !in withNumbers || eaten.any { it.meal == kind && it.numbers.kcal == null } },
        )
    }

    private fun kindOf(counted: List<MealNumbers>) = when {
        counted.any { it.status == NutritionStatus.PARTIAL } -> TotalKind.AT_LEAST
        counted.any { it.estimated } -> TotalKind.ESTIMATE
        else -> TotalKind.EXACT
    }

    /**
     * The room for [meal] on a day holding [meals]: the budget, less what's planned, less an amount set aside by weight
     * for every other meal that has no number yet and isn't open, shared by weight among the [open] ones. [without] is a
     * meal being replaced, which doesn't count against itself. Null numbers when there's no budget.
     */
    fun room(budget: DayBudget, slots: List<MealSlot>, meals: List<PlannedMeal>, open: List<MealKind>, meal: MealKind, without: String? = null): MealRoom {
        val kept = meals.filter { it.id != without && it.state == PlanEntryState.PLANNED }
        return MealRoom(
            kcalMax = budget.kcal?.let { share(it, slots, kept, open, meal) { n -> n.kcal } },
            proteinMinG = budget.proteinG?.let { share(it, slots, kept, open, meal) { n -> n.proteinG } },
        )
    }

    private fun share(whole: Double, slots: List<MealSlot>, kept: List<PlannedMeal>, open: List<MealKind>, meal: MealKind, of: (MealNumbers) -> Double?): Double {
        val weights = MealSlot.defaults().associate { it.kind to it.weight } + slots.associate { it.kind to it.weight.coerceAtLeast(0) }
        val all = weights.values.sum().takeIf { it > 0 } ?: return whole
        val known = kept.groupBy { it.meal }.filterValues { rows -> rows.all { of(it.numbers) != null } }
        val spent = kept.sumOf { of(it.numbers) ?: 0.0 }
        // The meal asked about shares what's left with the other open ones, whether or not it's planned for that day.
        val sharing = (open.filter { it !in known } + meal).toSet()
        val aside = weights.filterKeys { it !in sharing && it !in known }.values.sum() * whole / all
        val left = (whole - spent - aside).coerceAtLeast(0.0)
        val shared = sharing.sumOf { weights.getValue(it) }
        return if (shared > 0) left * weights.getValue(meal) / shared else left
    }

    /** Whether the fixed meals of some day leave a planned main meal under [SMALL_MEAL_KCAL]. */
    fun leavesTooLittle(budget: DayBudget, slots: List<MealSlot>, fixed: List<FixedMeal>, monday: LocalDate): Boolean {
        if (budget.kcal == null) return false
        return (0L until DAYS_IN_WEEK).any { offset ->
            val date = monday.plusDays(offset)
            val meals = fixedOn(date, fixed, emptyList())
            val open = slots.filter { date.dayOfWeek in it.plannedDays && meals.none { m -> m.meal == it.kind } }.map { it.kind }
            open.any { it != MealKind.SNACK && (room(budget, slots, meals, open, it).kcalMax ?: SMALL_MEAL_KCAL) < SMALL_MEAL_KCAL }
        }
    }

    private fun List<MealNumbers>.sum(of: (MealNumbers) -> Double?): Double? = mapNotNull(of).takeIf { it.isNotEmpty() }?.sum()

    const val DAYS_IN_WEEK = 7L
}

/** This fixed meal as a planned one. Its ID is made from the meal and the day, so two phones store the same one. */
fun FixedMeal.on(date: LocalDate) = PlannedMeal(
    id = "fixed:$id:$date",
    date = date,
    meal = meal,
    kind = PlanEntryKind.FIXED,
    title = name,
    fixedMealId = id,
    typed = MealNumbers(kcal, proteinG, carbsG, fatG, estimated = true),
)
