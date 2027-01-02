package app.forkbook.core.domain.plan

import app.forkbook.core.domain.taste.TasteProfile
import app.forkbook.core.model.MealKind
import app.forkbook.core.model.MealSlot
import app.forkbook.core.model.PlanEntryKind
import app.forkbook.core.model.PlannedCook
import app.forkbook.core.model.PlannedMeal
import app.forkbook.core.model.WeekDays
import java.time.LocalDate

/** An empty meal of the plan. */
data class OpenMeal(val date: LocalDate, val meal: MealKind)

/** What "Fill my week" goes by. */
data class FillRequest(
    /** The week's days as they are, and what's on them. */
    val days: List<PlanDay>,
    val today: LocalDate,
    val plan: FillPlan,
    val recipes: List<PlanRecipe>,
    val profile: TasteProfile = TasteProfile(),
    /** "Cook once, eat twice": a recipe's other servings fill one more meal. */
    val twice: Boolean = true,
    val prepDays: WeekDays = WeekDays.NONE,
    /** When each recipe was last planned or cooked, by its ID. */
    val lastOn: Map<String, LocalDate> = emptyMap(),
    /** Suggested already and not wanted: "Suggest again" and a meal's own "Another recipe". */
    val avoid: Set<String> = emptySet(),
    /** Uses what's left over too. Not when one suggested meal is being replaced: it would bring back what was turned down. */
    val leftovers: Boolean = true,
    /** Epoch milliseconds, for how long ago a recipe was swapped out. */
    val now: Long = 0,
)

/** The plan around the week: what meals are worth, and what's cooked already. */
data class FillPlan(val budget: DayBudget, val slots: List<MealSlot>, val cooks: List<PlannedCook>, val meals: List<PlannedMeal>)

/**
 * A week as suggested, before the user says yes (PLAN-18): new [cooks] and [meals], some of them leftovers of cooks that
 * were there. [unfilled] meals have no recipe that fits what the user set; they're named, never filled with a poor one.
 */
data class WeekFill(
    val cooks: List<PlannedCook> = emptyList(),
    val meals: List<PlannedMeal> = emptyList(),
    val unfilled: List<OpenMeal> = emptyList(),
    /** Each new recipe's ingredients the word lists couldn't read, by its ID. */
    val unread: Map<String, List<String>> = emptyMap(),
) {
    /** The new recipes in it. */
    val recipeIds: Set<String> get() = cooks.mapNotNullTo(HashSet()) { it.recipeId }

    /** Without [meal]: with everything from its cook when that's new here, or only this serving of something cooked before. */
    fun without(meal: PlannedMeal): WeekFill {
        val cook = cooks.firstOrNull { it.id == meal.cook?.id } ?: return copy(meals = meals.filter { it.id != meal.id })
        return copy(cooks = cooks - cook, meals = meals.filter { it.cook?.id != cook.id }, unread = unread - setOfNotNull(cook.recipeId))
    }

    /** This week with what [more] found for its open meals. */
    operator fun plus(more: WeekFill) = WeekFill(
        cooks + more.cooks,
        (meals + more.meals).sortedWith(compareBy({ it.date }, { it.meal.ordinal })),
        more.unfilled,
        unread + more.unread,
    )
}

/**
 * "Fill my week" (PLAN-18): picks recipes from the Library for the week's open meals, by rules and with no network. What's
 * left over goes first, then prep days, then each open day in turn. The same request always gives the same week.
 */
class WeekFiller(private val request: FillRequest, private val newId: () -> String) {
    private val ranking = MealRanking(request.profile, request.now)
    private val open = request.days.filter { it.date >= request.today }.flatMap { day -> day.open.map { OpenMeal(day.date, it) } }.toMutableList()
    private val asked = open.toList()
    private val cooks = mutableListOf<PlannedCook>()
    private val meals = mutableListOf<PlannedMeal>()
    private val unread = HashMap<String, List<String>>()
    private val byId = request.recipes.associateBy { it.recipe.id }

    /** The recipes the week has: planned before, then picked here. */
    private val week = request.days.flatMap { day -> day.meals.mapNotNull { it.cook?.recipeId } + day.batches.mapNotNull { it.recipeId } }
        .distinct().mapNotNull(byId::get).toMutableList()

    fun fill(): WeekFill {
        if (request.leftovers) placeLeftovers()
        request.days.filter { it.date >= request.today && it.date.dayOfWeek in request.prepDays }.forEach(::prepare)
        while (open.isNotEmpty()) pickFor(open.first())
        val unfilled = asked.filter { slot -> meals.none { it.date == slot.date && it.meal == slot.meal } }
        return WeekFill(cooks, meals.sortedWith(compareBy({ it.date }, { it.meal.ordinal })), unfilled, unread)
    }

    /** What's cooked and has no day yet, while the fridge keeps it. */
    private fun placeLeftovers() {
        Leftovers.list(request.plan.cooks, request.plan.meals).forEach { left ->
            val cook = left.cook
            // Turned down while suggesting: it doesn't come back by itself.
            val candidate = cook.recipeId?.takeIf { it !in request.avoid }?.let(byId::get) ?: return@forEach
            repeat(MealPrep.daysFor(left.servings).coerceAtMost(MOST_LEFTOVERS)) {
                val spot = open.firstOrNull { it.date > cook.date && it.date <= cook.date.plusDays(MealPrep.FRIDGE_DAYS) && fits(candidate, it) } ?: return@forEach
                place(cook, spot, 1.0)
            }
        }
    }

    /** A prep day with nothing to cook ahead yet gets one recipe for the days after it. */
    private fun prepare(day: PlanDay) {
        if (day.batches.isNotEmpty() || MealPrep.toPrepare(day.date, request.plan.cooks, request.plan.meals).isNotEmpty()) return
        val after = open.filter { it.date > day.date && it.date <= day.date.plusDays(MealPrep.FRIDGE_DAYS) }
        val first = after.firstOrNull { it.meal == MealKind.DINNER || it.meal == MealKind.LUNCH } ?: return
        val spots = after.filter { it.meal == first.meal }
        if (spots.size < 2) return
        val best = ranked(first, anyTime = true).firstOrNull { MealPrep.daysFor(it.recipe.openingServings) >= 2 } ?: return
        val cook = cook(best, day.date)
        spots.filter { fits(best.of, it) }.take(MealPrep.daysFor(cook.servings)).forEach { place(cook, it, 1.0) }
    }

    private fun pickFor(spot: OpenMeal) {
        val best = ranked(spot).firstOrNull()
        if (best == null) {
            open.remove(spot)
            return
        }
        val cook = cook(best, spot.date)
        place(cook, spot, best.servings)
        if (!request.twice || spot.meal == MealKind.SNACK || cook.servings - best.servings < 1) return
        // Two days later before three, and the next day last: the same dinner twice running only when there's no other place.
        listOf(2L, MealPrep.FRIDGE_DAYS, 1L).firstNotNullOfOrNull { days -> open.firstOrNull { it == OpenMeal(spot.date.plusDays(days), spot.meal) && fits(best.of, it) } }
            ?.let { place(cook, it, 1.0) }
    }

    private fun ranked(spot: OpenMeal, anyTime: Boolean = false): List<RankedRecipe> {
        val used = week.mapTo(HashSet()) { it.recipe.id }
        val at = MealSpot(spot.date, spot.meal, room(spot), week, request.lastOn, anyTime)
        val best = ranking.suggest(request.recipes.filter { it.recipe.id !in used }, at).filterNot { it.unwanted }
        // What was suggested before comes back only when nothing else is left.
        return best.filter { it.recipe.id !in request.avoid }.ifEmpty { best }
    }

    /** One serving of a recipe that's made anyway, under what the day has room for. */
    private fun fits(candidate: PlanRecipe, spot: OpenMeal): Boolean {
        val ranked = ranking.rank(candidate, MealSpot(spot.date, spot.meal, room(spot), anyTime = true))
        return ranked != null && !ranked.unwanted && ranked.servings >= 1
    }

    private fun room(spot: OpenMeal): MealRoom {
        val day = request.days.first { it.date == spot.date }
        val plan = request.plan
        return PlanMath.room(plan.budget, plan.slots, day.meals + meals.filter { it.date == spot.date }, open.filter { it.date == spot.date }.map { it.meal }, spot.meal).rounded()
    }

    private fun cook(ranked: RankedRecipe, date: LocalDate): PlannedCook {
        val recipe = ranked.recipe
        val made = maxOf(recipe.openingServings, ranked.servings)
        val cook = PlannedCook(newId(), recipe.id, recipe.title, date, made, numbers = ranked.of.numbers, recipe = recipe)
        cooks += cook
        week += ranked.of
        if (ranked.check.unread.isNotEmpty()) unread[recipe.id] = ranked.check.unread
        return cook
    }

    private fun place(cook: PlannedCook, spot: OpenMeal, servings: Double) {
        meals += PlannedMeal(newId(), spot.date, spot.meal, PlanEntryKind.COOK, cook.title, servings, cook = cook, position = Long.MAX_VALUE)
        open.remove(spot)
    }

    private companion object {
        /** Of something cooked before: enough to use it up without a week of the same. */
        const val MOST_LEFTOVERS = 2
    }
}
