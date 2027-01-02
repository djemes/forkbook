package app.forkbook.core.domain.plan

import app.forkbook.core.domain.taste.IngredientText
import app.forkbook.core.domain.taste.RecipeTraits
import app.forkbook.core.domain.taste.TasteProfile
import app.forkbook.core.model.CookState
import app.forkbook.core.model.CuisineGroup
import app.forkbook.core.model.DietFocus
import app.forkbook.core.model.DietRule
import app.forkbook.core.model.Equipment
import app.forkbook.core.model.FixedMeal
import app.forkbook.core.model.MealKind
import app.forkbook.core.model.MealSlot
import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.Origin
import app.forkbook.core.model.PlanEntryKind
import app.forkbook.core.model.PlannedCook
import app.forkbook.core.model.PlannedMeal
import app.forkbook.core.model.Rating
import app.forkbook.core.model.RecipeGroups
import app.forkbook.core.model.RecipeSummary
import app.forkbook.core.model.SwapReason
import app.forkbook.core.model.TasteKind
import app.forkbook.core.model.TasteRule
import app.forkbook.core.model.TasteSubject
import app.forkbook.core.model.TypeGroup
import app.forkbook.core.model.WeekDays
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

/** PLAN-17 and PLAN-18 on made-up weeks. January 4, 2027 is a Monday. */
class WeekFillerTest {
    private val monday = LocalDate.of(2027, 1, 4)

    @Suppress("LongParameterList") // A recipe in one line.
    private fun recipe(
        id: String, vararg foods: String, kcal: Double? = 550.0, protein: Double = 35.0, minutes: Int? = 30, type: TypeGroup = TypeGroup.MAINS,
        cuisine: CuisineGroup = CuisineGroup.OTHER, rating: Rating? = null, servings: Double = 4.0, steps: List<String> = emptyList(),
    ) = PlanRecipe(
        RecipeSummary(
            id = id, title = id, coverImagePath = null, origin = Origin.MANUAL, sourcePlatform = null, isFavorite = false, personalOnly = false, totalMin = minutes,
            servings = servings, cuisine = null, createdAt = 0, lastCookedAt = null, kcalPerServing = kcal, proteinGPerServing = protein, carbsGPerServing = 50.0,
            nutritionStatus = if (kcal == null) NutritionStatus.UNAVAILABLE else NutritionStatus.CALCULATED, rating = rating,
        ),
        RecipeTraits.of(id, foods.map { IngredientText(it) }, steps, RecipeGroups(cuisine, type)),
    )

    private val library = listOf(
        recipe("salmon bake", "salmon", "broccoli", cuisine = CuisineGroup.AMERICAN),
        recipe("chicken curry", "chicken", "onion", "rice", cuisine = CuisineGroup.INDIAN),
        recipe("beef tacos", "ground beef", "onion", "tortillas", cuisine = CuisineGroup.MEXICAN),
        recipe("bean chili", "black beans", "tomato", "onion", cuisine = CuisineGroup.MEXICAN, protein = 22.0),
        recipe("pork stir-fry", "pork", "rice", "soy sauce", cuisine = CuisineGroup.ASIAN),
        recipe("tofu bowl", "tofu", "rice", "soy sauce", cuisine = CuisineGroup.ASIAN, protein = 28.0),
        recipe("brownies", "chocolate", "butter", "flour", type = TypeGroup.DESSERTS),
    )

    @Suppress("LongParameterList") // What a week is made of.
    private fun fill(
        recipes: List<PlanRecipe> = library, profile: TasteProfile = TasteProfile(), twice: Boolean = false, budget: DayBudget = DayBudget(), today: LocalDate = monday,
        slots: List<MealSlot> = MealSlot.defaults(), fixed: List<FixedMeal> = emptyList(), cooks: List<PlannedCook> = emptyList(), meals: List<PlannedMeal> = emptyList(),
        prep: WeekDays = WeekDays.NONE, avoid: Set<String> = emptySet(), lastOn: Map<String, LocalDate> = emptyMap(),
    ): WeekFill {
        val days = PlanMath.days(monday, 7, today, slots, fixed, meals, cooks)
        var id = 0
        return WeekFiller(FillRequest(days, today, FillPlan(budget, slots, cooks, meals), recipes, profile, twice, prep, lastOn, avoid)) { "n${id++}" }.fill()
    }

    private fun WeekFill.titles() = meals.map { it.title }

    @Test fun `each open dinner gets its own recipe, and dessert is never one`() {
        val week = fill()
        assertThat(week.titles()).containsNoDuplicates()
        assertThat(week.titles()).doesNotContain("brownies")
        assertThat(week.meals).hasSize(6)
        // Six dinners in the Library and seven days: the last one is named, not filled with a repeat.
        assertThat(week.unfilled).containsExactly(OpenMeal(monday.plusDays(6), MealKind.DINNER))
        assertThat(fill()).isEqualTo(week)
    }

    @Test fun `cook once, eat twice puts two days between when it can`() {
        val week = fill(twice = true)
        assertThat(week.unfilled).isEmpty()
        assertThat(week.cooks).hasSize(4)
        val first = week.meals.filter { it.cook?.id == week.cooks.first().id }.map { it.date }
        assertThat(first).containsExactly(monday, monday.plusDays(2)).inOrder()
        week.meals.forEach { assertThat(it.date).isAtLeast(it.cook!!.date) }
    }

    @Test fun `days that have passed and meals already planned stay as they are`() {
        val wednesday = monday.plusDays(2)
        val week = fill(today = wednesday)
        assertThat(week.meals.minOf { it.date }).isEqualTo(wednesday)
        val out = PlannedMeal("out", wednesday, MealKind.DINNER, PlanEntryKind.OUT, "Eating out")
        assertThat(fill(today = wednesday, meals = listOf(out)).meals.map { it.date }).doesNotContain(wednesday)
    }

    @Test fun `a diet style and never use filter, and a dislike is left for the user to pick`() {
        val vegan = fill(profile = TasteProfile(diet = DietRule.VEGAN))
        assertThat(vegan.titles().toSet()).containsExactly("bean chili", "tofu bowl")
        val never = TasteProfile(listOf(TasteRule(TasteKind.NEVER, TasteSubject.FOOD, "#SOY"), TasteRule(TasteKind.DISLIKE, TasteSubject.FOOD, "salmon")))
        assertThat(fill(profile = never).titles()).containsNoneOf("tofu bowl", "pork stir-fry", "salmon bake")
        val ranked = MealRanking(never).suggest(library, MealSpot(monday, MealKind.DINNER))
        assertThat(ranked.last().recipe.id).isEqualTo("salmon bake")
        assertThat(ranked.last().unwanted).isTrue()
        assertThat(fill(listOf(recipe("cod", "cod", rating = Rating.NOT_AGAIN))).meals).isEmpty()
    }

    @Test fun `the kitchen and the time are kept to, and a prep day may take longer`() {
        val roast = recipe("roast", "chicken", minutes = 120, steps = listOf("Roast in the oven."))
        assertThat(fill(listOf(roast), TasteProfile(missing = setOf(Equipment.OVEN))).meals).isEmpty()
        val busy = TasteProfile(weekdayMinutes = 45)
        assertThat(fill(listOf(roast), busy).meals.single().date).isEqualTo(monday.plusDays(5))
        val sunday = WeekDays.NONE.with(DayOfWeek.MONDAY, true)
        val prepared = fill(listOf(roast), busy, prep = sunday)
        assertThat(prepared.cooks.first().date).isEqualTo(monday)
        assertThat(prepared.meals.map { it.date }).containsExactly(monday.plusDays(1), monday.plusDays(2), monday.plusDays(3))
    }

    @Test fun `a meal fits its room, in more or fewer servings`() {
        val lunch = FixedMeal("work", "Work lunch", MealKind.LUNCH, WeekDays.ALL, 700.0)
        val budget = DayBudget(2_000.0)
        // 2,000 less 700, breakfast and snacks leaves 600.
        fun servings(kcal: Double) = fill(listOf(recipe("x", "chicken", kcal = kcal)), budget = budget, fixed = listOf(lunch)).meals.firstOrNull()?.servings
        assertThat(servings(590.0)).isEqualTo(1.0)
        assertThat(servings(380.0)).isEqualTo(1.5)
        assertThat(servings(700.0)).isEqualTo(0.75)
        assertThat(servings(900.0)).isNull()
        val week = fill(budget = budget, fixed = listOf(lunch), twice = true)
        PlanMath.days(monday, 7, monday, MealSlot.defaults(), listOf(lunch), week.meals, week.cooks).forEach { assertThat(it.total.kcal!!).isAtMost(1_300.0) }
    }

    @Test fun `protein, ratings and likes move a recipe up`() {
        fun first(recipes: List<PlanRecipe>, profile: TasteProfile = TasteProfile(), room: MealRoom = MealRoom(null, null)) =
            MealRanking(profile).suggest(recipes, MealSpot(monday, MealKind.DINNER, room)).first().recipe.id
        assertThat(first(library, room = MealRoom(600.0, 35.0))).isNotEqualTo("bean chili")
        assertThat(first(library + recipe("loved", "beef", rating = Rating.LOVED))).isEqualTo("loved")
        assertThat(first(library, TasteProfile(listOf(TasteRule(TasteKind.LIKE, TasteSubject.FOOD, "tofu"))))).isEqualTo("tofu bowl")
        assertThat(first(library, TasteProfile(listOf(TasteRule(TasteKind.LIKE, TasteSubject.CUISINE, "INDIAN"))))).isEqualTo("chicken curry")
        assertThat(first(library, TasteProfile(focus = DietFocus.HIGH_FIBER))).isEqualTo("bean chili")
        val two = listOf(recipe("steak", "beef"), recipe("greek fish", "cod", "olive oil", "lemon", "tomatoes"))
        assertThat(first(two, TasteProfile(focus = DietFocus.MEDITERRANEAN))).isEqualTo("greek fish")
        assertThat(first(listOf(recipe("a", "beef", protein = 15.0), recipe("b", "beef", protein = 50.0)), TasteProfile(focus = DietFocus.HIGH_PROTEIN))).isEqualTo("b")
    }

    @Test fun `what was had, skipped or swapped out lately waits`() {
        val two = listOf(recipe("a", "chicken"), recipe("b", "chicken"))
        fun first(profile: TasteProfile = TasteProfile(), lastOn: Map<String, LocalDate> = emptyMap(), now: Long = 0) =
            MealRanking(profile, now).suggest(two, MealSpot(monday, MealKind.DINNER, lastOn = lastOn)).first().recipe.id
        assertThat(first()).isEqualTo("a")
        assertThat(first(lastOn = mapOf("a" to monday.minusDays(3)))).isEqualTo("b")
        assertThat(first(lastOn = mapOf("a" to monday.minusDays(20)))).isEqualTo("a")
        assertThat(first(TasteProfile(skips = mapOf("a" to 3)))).isEqualTo("b")
        assertThat(first(TasteProfile(skips = mapOf("a" to 2)))).isEqualTo("a")
        assertThat(first(TasteProfile(swappedAt = mapOf("a" to 0L)), now = 1_000)).isEqualTo("b")
    }

    @Test fun `variety keeps the same protein from filling the week`() {
        val chicken = (1..5).map { recipe("chicken $it", "chicken", cuisine = CuisineGroup.ITALIAN) }
        val fish = recipe("zander", "cod", cuisine = CuisineGroup.FRENCH)
        assertThat(fill(chicken + fish).titles().take(2)).contains("zander")
    }

    @Test fun `what's cooked already is used first, while the fridge keeps it`() {
        val sunday = monday.minusDays(1)
        val cook = PlannedCook("old", "chicken curry", "chicken curry", sunday, 5.0, state = CookState.COOKED, recipe = library[1].recipe)
        val week = fill(cooks = listOf(cook))
        assertThat(week.meals.filter { it.cook?.id == "old" }.map { it.date }).containsExactly(monday, monday.plusDays(1))
        assertThat(week.cooks.map { it.id }).doesNotContain("old")
        assertThat(fill(cooks = listOf(cook.copy(date = monday.minusDays(5)))).meals.filter { it.cook?.id == "old" }).isEmpty()
        assertThat(fill(cooks = listOf(cook), avoid = setOf("chicken curry")).meals.none { it.cook?.id == "old" }).isTrue()
    }

    @Test fun `suggest again leaves out what was suggested, until nothing else is left`() {
        val first = fill(library, twice = true)
        val used = first.cooks.mapNotNull { it.recipeId }.toSet()
        val again = fill(library, twice = true, avoid = used)
        assertThat(again.cooks.take(2).mapNotNull { it.recipeId }.none { it in used }).isTrue()
        assertThat(fill(avoid = library.map { it.recipe.id }.toSet()).meals).hasSize(6)
    }

    @Test fun `a recipe it can't read is named`() {
        val curry = recipe("thai curry", "chicken", "red curry paste")
        assertThat(fill(listOf(curry), TasteProfile(diet = DietRule.PESCATARIAN)).meals).isEmpty()
        val profile = TasteProfile(listOf(TasteRule(TasteKind.NEVER, TasteSubject.FOOD, "#SHELLFISH")))
        assertThat(fill(listOf(curry), profile).unread).containsExactly("thai curry", listOf("red curry paste"))
    }

    @Test fun `a swap follows the reason`() {
        val old = recipe("old", "chicken", "cilantro", minutes = 45, cuisine = CuisineGroup.MEXICAN)
        val slow = recipe("a slow", "beef", minutes = 90)
        val quick = recipe("quick", "beef", minutes = 20, rating = Rating.NOT_AGAIN)
        val alike = recipe("alike", "chicken", "cilantro", minutes = 45, cuisine = CuisineGroup.MEXICAN, rating = Rating.LIKED)
        val spot = MealSpot(monday, MealKind.DINNER)
        fun order(why: SwapWhy = SwapWhy()) = MealSwap.options(old, listOf(old, slow, quick, alike), spot, TasteProfile(), why).map { it.recipe.id }
        assertThat(order()).containsExactly("alike", "a slow", "quick").inOrder()
        assertThat(order(SwapWhy(SwapReason.TOO_LONG)).first()).isEqualTo("quick")
        assertThat(order(SwapWhy(SwapReason.NOT_IN_THE_MOOD)).first()).isEqualTo("a slow")
        assertThat(order(SwapWhy(SwapReason.INGREDIENT, "cilantro")).last()).isEqualTo("alike")
    }
}
