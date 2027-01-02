package app.forkbook.core.data.plan

import app.forkbook.core.data.Clock
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.recipe.LibraryRepository
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.data.taste.RecipeTraitsRepository
import app.forkbook.core.data.taste.TasteRepository
import app.forkbook.core.data.today
import app.forkbook.core.domain.plan.BudgetFloor
import app.forkbook.core.domain.plan.DayBudget
import app.forkbook.core.domain.plan.FillPlan
import app.forkbook.core.domain.plan.FillRequest
import app.forkbook.core.domain.plan.MealSpot
import app.forkbook.core.domain.plan.MealSwap
import app.forkbook.core.domain.plan.PlanMath
import app.forkbook.core.domain.plan.PlanRecipe
import app.forkbook.core.domain.plan.RankedRecipe
import app.forkbook.core.domain.plan.SwapWhy
import app.forkbook.core.domain.plan.WeekFill
import app.forkbook.core.domain.plan.WeekFiller
import app.forkbook.core.domain.taste.DietRules
import app.forkbook.core.domain.taste.RecipeCheck
import app.forkbook.core.model.DietRule
import app.forkbook.core.model.LibraryQuery
import app.forkbook.core.model.PlanEntryState
import app.forkbook.core.model.PlannedMeal
import app.forkbook.core.model.TasteRule
import app.forkbook.core.model.WeekDays
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/** A recipe's [check], and what it was checked against. */
data class CheckedRecipe(val check: RecipeCheck, val diet: DietRule?, val never: List<TasteRule>)

/** Suggests recipes for the plan from the Library (PLAN-17, PLAN-18): on the phone, with no AI and no network. It changes nothing by itself. */
@Singleton
class PlanSuggester @Inject constructor(
    db: ForkbookDatabase,
    private val library: LibraryRepository,
    private val traits: RecipeTraitsRepository,
    private val taste: TasteRepository,
    private val plan: PlanRepository,
    private val settings: SettingsRepository,
    private val clock: Clock,
) {
    private val dao = db.recipeDao()

    /** Every recipe against the user's diet style and "Never use" foods, by ID; empty when neither is set. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val checks: Flow<Map<String, RecipeCheck>> = taste.profile.flatMapLatest { profile ->
        if (profile.checks) traits.observe().map { all -> all.mapValues { DietRules.check(it.value, profile) } } else flowOf(emptyMap())
    }.distinctUntilChanged()

    /** One recipe, for its page; null when there's nothing to check it against. */
    fun check(recipeId: String): Flow<CheckedRecipe?> = combine(checks, taste.profile) { all, profile ->
        all[recipeId]?.let { CheckedRecipe(it, profile.diet, profile.neverUse) }
    }.distinctUntilChanged()

    /** What a recipe is made of, in its own words: to say which ingredient isn't liked. */
    suspend fun ingredients(recipeId: String): List<String> = traits.observe().first()[recipeId]?.lines?.map { it.name }?.distinct().orEmpty()

    /**
     * A week for the open meals from today on, in the week starting [start]. Null under the lowest daily budget, where
     * Forkbook doesn't choose meals by itself (PLAN-2).
     */
    suspend fun fill(start: LocalDate, twice: Boolean, avoid: Set<String> = emptySet()): WeekFill? = fill(start, twice, avoid, null)

    /** Something else in place of [meal], with the rest of the suggested week as it is. */
    suspend fun another(start: LocalDate, twice: Boolean, week: WeekFill, meal: PlannedMeal, avoid: Set<String>): WeekFill? {
        val rest = week.without(meal)
        return fill(start, twice, avoid + setOfNotNull(meal.cook?.recipeId), rest)?.let { rest + it }
    }

    private suspend fun fill(start: LocalDate, twice: Boolean, avoid: Set<String>, kept: WeekFill?): WeekFill? {
        val planning = settings.settings.first().planning
        if (!BudgetFloor.plansByItself(planning.budgetKcal)) return null
        val data = plan.read(start.minusDays(LOOK_BACK_DAYS)).let { if (kept == null) it else it.copy(cooks = it.cooks + kept.cooks, meals = it.meals + kept.meals) }
        val recipes = candidates()
        val request = FillRequest(
            days = data.days(start, PlanMath.DAYS_IN_WEEK.toInt(), clock.today()),
            today = clock.today(),
            plan = FillPlan(DayBudget(planning.budgetKcal, planning.proteinG), data.slots, data.cooks, data.meals),
            recipes = recipes,
            profile = taste.profile.first(),
            twice = twice,
            prepDays = WeekDays(planning.prepDays),
            lastOn = lastOn(start, data, recipes),
            avoid = avoid,
            leftovers = kept == null,
            now = clock.now(),
        )
        return withContext(Dispatchers.Default) { WeekFiller(request) { UUID.randomUUID().toString() }.fill() }
    }

    /** Other recipes for [meal], best first. */
    suspend fun swaps(meal: PlannedMeal, why: SwapWhy = SwapWhy()): List<RankedRecipe> {
        val planning = settings.settings.first().planning
        val data = plan.read(meal.date.minusDays(LOOK_BACK_DAYS))
        val recipes = candidates()
        val byId = recipes.associateBy { it.recipe.id }
        val day = data.days(meal.date, 1, clock.today()).single()
        val around = meal.date.minusDays(AROUND_DAYS)..meal.date.plusDays(AROUND_DAYS)
        val spot = MealSpot(
            date = meal.date,
            meal = meal.meal,
            room = PlanMath.room(DayBudget(planning.budgetKcal, planning.proteinG), data.slots, day.meals, day.open, meal.meal, without = meal.id).rounded(),
            others = data.meals.filter { it.date in around && it.cook?.id != meal.cook?.id }.mapNotNull { byId[it.cook?.recipeId] }.distinct(),
            lastOn = lastOn(meal.date, data, recipes),
        )
        val profile = taste.profile.first()
        return withContext(Dispatchers.Default) { MealSwap.options(byId[meal.cook?.recipeId], recipes, spot, profile, why, clock.now()) }
    }

    private suspend fun candidates(): List<PlanRecipe> {
        val known = traits.observe().first()
        val estimated = dao.estimatedRecipes().toSet()
        return library.library(LibraryQuery()).mapNotNull { recipe -> known[recipe.id]?.let { PlanRecipe(recipe, it, recipe.id in estimated) } }
    }

    /** The day nearest [date] each recipe was planned or cooked on. */
    private fun lastOn(date: LocalDate, data: PlanData, recipes: List<PlanRecipe>): Map<String, LocalDate> {
        val planned = data.meals.filter { it.state == PlanEntryState.PLANNED }.mapNotNull { meal -> meal.cook?.recipeId?.let { it to meal.date } }
        val cooked = recipes.mapNotNull { r -> r.recipe.lastCookedAt?.let { r.recipe.id to Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() } }
        return (planned + cooked).groupBy({ it.first }, { it.second }).mapValues { (_, days) -> days.minBy { abs(it.toEpochDay() - date.toEpochDay()) } }
    }

    private companion object {
        /** As far back as what was had still counts. */
        const val LOOK_BACK_DAYS = 14L

        /** The days around a meal that it should differ from. */
        const val AROUND_DAYS = 3L
    }
}
