package app.forkbook.ui.plan

import app.forkbook.core.data.plan.PlanData
import app.forkbook.core.domain.plan.DayBudget
import app.forkbook.core.domain.plan.Leftovers
import app.forkbook.core.domain.plan.PlanMath
import app.forkbook.core.model.CookState
import app.forkbook.core.model.FixedMeal
import app.forkbook.core.model.MealKind
import app.forkbook.core.model.MealNumbers
import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.Origin
import app.forkbook.core.model.PlanEntryKind
import app.forkbook.core.model.PlanEntryState
import app.forkbook.core.model.PlannedCook
import app.forkbook.core.model.PlannedMeal
import app.forkbook.core.model.Rating
import app.forkbook.core.model.RecipeSummary
import app.forkbook.core.model.WeekDays
import java.time.DayOfWeek
import java.time.LocalDate

/** A week of someone who buys lunch at work and plans dinners: Wednesday, January 6, 2027, in the US. */
object PlanSamples {
    val today: LocalDate = LocalDate.of(2027, 1, 6)
    private val sunday = LocalDate.of(2027, 1, 3)

    fun recipe(id: String, title: String, kcal: Double?, protein: Double?, status: NutritionStatus = NutritionStatus.CALCULATED, rating: Rating? = null) = RecipeSummary(
        id = id, title = title, coverImagePath = null, origin = Origin.MANUAL, sourcePlatform = null, isFavorite = false, personalOnly = false, totalMin = 35,
        servings = 4.0, cuisine = null, createdAt = 0, lastCookedAt = null, kcalPerServing = kcal, proteinGPerServing = protein, nutritionStatus = status, rating = rating,
    )

    val chili = recipe("chili", "Turkey and black bean chili", 520.0, 41.0, rating = Rating.LOVED)
    val salmon = recipe("salmon", "Salmon with roasted broccoli", 560.0, 39.0)
    val curry = recipe("curry", "Chickpea curry", 610.0, 19.0, NutritionStatus.PARTIAL)
    val lasagna = recipe("lasagna", "Weeknight lasagna", 780.0, 38.0)
    val recipes = listOf(chili, salmon, curry, lasagna)

    val lunch = FixedMeal("work", "Work lunch", MealKind.LUNCH, WeekDays.WORKDAYS, 700.0, 30.0)

    private fun cook(recipe: RecipeSummary, date: LocalDate, servings: Double, state: CookState = CookState.PLANNED) = PlannedCook(
        "cook-${recipe.id}", recipe.id, recipe.title, date, servings, state = state,
        numbers = MealNumbers(recipe.kcalPerServing, recipe.proteinGPerServing, status = recipe.nutritionStatus!!), recipe = recipe,
    )

    private fun meal(cook: PlannedCook, date: LocalDate, servings: Double = 1.0, state: PlanEntryState = PlanEntryState.PLANNED) =
        PlannedMeal("${cook.recipeId}-$date", date, MealKind.DINNER, PlanEntryKind.COOK, cook.title, servings, state, cook)

    private val chiliCook = cook(chili, sunday, 6.0, CookState.COOKED)
    private val salmonCook = cook(salmon, today, 2.0)
    private val lasagnaCook = cook(lasagna, today.plusDays(2), 4.0)

    val data = PlanData(
        fixed = listOf(lunch),
        cooks = listOf(chiliCook, salmonCook, lasagnaCook),
        meals = listOf(
            meal(chiliCook, sunday),
            meal(chiliCook, sunday.plusDays(1)),
            meal(salmonCook, today),
            meal(chiliCook, today.plusDays(1)),
            meal(lasagnaCook, today.plusDays(2), 1.5),
            PlannedMeal("out", today.plusDays(2), MealKind.SNACK, PlanEntryKind.OUT, "Ice cream with Ana", typed = MealNumbers(300.0, estimated = true)),
        ),
    )

    /** Six servings made today, one a day from tomorrow: three in the fridge and two in the freezer. */
    val prep = cook(chili, today, 6.0).let { batch ->
        PlanData(fixed = listOf(lunch), cooks = listOf(batch), meals = (1L..5L).map { meal(batch, today.plusDays(it)) })
    }

    fun state(data: PlanData = this.data, budget: DayBudget = DayBudget(2_000.0, 120.0), now: LocalDate = today) = PlanUiState(
        loaded = true,
        today = now,
        start = sunday,
        days = data.days(sunday, PlanMath.DAYS_IN_WEEK.toInt(), now),
        leftovers = Leftovers.list(data.cooks, data.meals),
        budget = budget,
        data = data,
    )

    val planning = PlanningUiState(
        loaded = true,
        fixed = listOf(lunch),
        budget = DayBudget(2_000.0, 120.0),
        monday = sunday.plusDays(1),
        prepDays = WeekDays.NONE.with(DayOfWeek.SUNDAY, true),
    )
}
