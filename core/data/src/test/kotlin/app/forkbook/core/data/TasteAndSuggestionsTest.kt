package app.forkbook.core.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.domain.plan.OpenMeal
import app.forkbook.core.domain.plan.SwapWhy
import app.forkbook.core.model.DietRule
import app.forkbook.core.model.FoodGroup
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.MealKind.DINNER
import app.forkbook.core.model.PlanEntryState
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.Step
import app.forkbook.core.model.SwapReason
import app.forkbook.core.model.TasteKind
import app.forkbook.core.model.TasteOrigin
import app.forkbook.core.model.TasteRule
import app.forkbook.core.model.TasteSignalKind
import app.forkbook.core.model.TasteState
import app.forkbook.core.model.TasteSubject
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId

/** Taste, Swap and Fill my week on the real database (PLAN-15 to PLAN-19). */
@RunWith(AndroidJUnit4::class)
class TasteAndSuggestionsTest {
    private val t = TestDb()

    @Before fun monday() {
        t.now = MONDAY.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    @After fun close() = t.close()

    private suspend fun add(id: String, title: String, vararg lines: String, servings: Double = 4.0) = t.repository.save(
        Recipe(id, title, servings = servings, ingredients = lines.mapIndexed { i, l -> Ingredient("$id-$i", l) }, steps = listOf(Step("$id-s", "Cook."))),
    )

    private suspend fun library() {
        add("fish", "Salmon with rice", "500 g salmon", "200 g rice")
        add("curry", "Chicken curry", "500 g chicken thighs", "1 onion")
        add("chili", "Black bean chili", "400 g black beans", "2 tomatoes")
        add("tofu", "Tofu stir-fry", "400 g tofu", "2 tbsp soy sauce")
    }

    private suspend fun read() = t.plan.read(MONDAY)

    private suspend fun signals() = t.db.tasteDao().planSignals()

    private suspend fun rules() = t.taste.rules.first()

    @Test fun aSwapReplacesTheCookAndItsLeftoversAndUndoBringsAllBack() = runTest {
        library()
        t.plan.addRecipe("fish", MONDAY, DINNER)
        t.plan.addLeftover(read().cooks.single().id, MONDAY.plusDays(1), DINNER)
        t.db.planDao().setShopped(read().cooks.single().id, 4.0, 1)
        val before = read()
        val undo = t.plan.swap(before.meals.first().id, "curry", why = SwapWhy(SwapReason.TOO_LONG))!!
        val after = read()
        assertThat(after.meals.map { it.id }).isEqualTo(before.meals.map { it.id })
        assertThat(after.meals.map { it.title }.toSet()).containsExactly("Chicken curry")
        assertThat(after.cooks.single().servings).isEqualTo(4.0)
        // Another cook to the shopping list, so it offers to follow.
        assertThat(after.cooks.single().id).isNotEqualTo(before.cooks.single().id)
        assertThat(after.shopped).isEmpty()
        assertThat(signals().map { it.kind to it.recipeId }).containsExactly(TasteSignalKind.SWAPPED to "fish", TasteSignalKind.CHOSEN to "curry")
        assertThat(signals().first { it.kind == TasteSignalKind.SWAPPED }.reason).isEqualTo("TOO_LONG")
        t.plan.undo(undo)
        assertThat(read()).isEqualTo(before)
        assertThat(signals()).isEmpty()
    }

    @Test fun swappingALeftoverLeavesItsCookAlone() = runTest {
        library()
        t.plan.addRecipe("fish", MONDAY, DINNER)
        t.plan.addLeftover(read().cooks.single().id, MONDAY.plusDays(1), DINNER)
        t.plan.swap(read().meals.last().id, "chili", mine = 1.5)
        val after = read()
        assertThat(after.meals.map { it.title to it.servings }).containsExactly("Salmon with rice" to 1.0, "Black bean chili" to 1.5).inOrder()
        assertThat(after.cooks.map { it.date }).containsExactly(MONDAY, MONDAY.plusDays(1))
    }

    @Test fun threeSwapsOfTheSameFoodAskAndTheAnswerHolds() = runTest {
        library()
        val why = SwapWhy(SwapReason.INGREDIENT, "salmon")
        val undo = (0L..2L).map { day ->
            t.plan.addRecipe("fish", MONDAY.plusDays(day), DINNER)
            t.plan.swap(read().meals.last().id, "curry", why = why)!!
        }
        val asked = rules().single()
        assertThat(asked.foodGroup).isEqualTo(FoodGroup.FISH)
        assertThat(asked.state).isEqualTo(TasteState.SUGGESTED)
        assertThat(asked.evidence).isEqualTo(3)
        // Undoing one of the swaps takes the question back.
        t.plan.undo(undo.last())
        assertThat(rules()).isEmpty()
        t.plan.swap(read().meals.last().id, "curry", why = why)
        t.taste.answer(rules().single(), yes = false)
        assertThat(rules()).isEmpty()
        t.plan.addRecipe("fish", MONDAY.plusDays(4), DINNER)
        t.plan.swap(read().meals.last().id, "curry", why = why)
        assertThat(rules()).isEmpty()

        val gone = t.taste.forget()
        assertThat(signals()).isEmpty()
        t.taste.restore(gone)
        assertThat(signals()).hasSize(8)
    }

    @Test fun aYesCountsUntilItsTakenOff() = runTest {
        val asked = TasteRule(TasteKind.DISLIKE, TasteSubject.FOOD, "#FISH", TasteOrigin.LEARNED, TasteState.SUGGESTED, 3)
        t.taste.answer(asked, yes = true)
        assertThat(rules().single().state).isEqualTo(TasteState.ACTIVE)
        t.taste.remove(rules().single())
        assertThat(rules()).isEmpty()
        assertThat(t.db.tasteDao().rules().single().state).isEqualTo(TasteState.DISMISSED)
        // Typing it again is the user's own word.
        t.taste.set(TasteRule(TasteKind.NEVER, TasteSubject.FOOD, " Fish "))
        assertThat(rules().single()).isEqualTo(TasteRule(TasteKind.NEVER, TasteSubject.FOOD, "#FISH"))
    }

    @Test fun aSkippedMealIsCountedOnceAndOnlyWhileSkipped() = runTest {
        library()
        t.plan.addRecipe("fish", MONDAY, DINNER)
        val id = read().meals.single().id
        repeat(2) { t.plan.setSkipped(id, true) }
        assertThat(t.taste.profile.first().skips).containsExactly("fish", 1)
        t.plan.setSkipped(id, false)
        assertThat(signals()).isEmpty()
    }

    @Test fun fillMyWeekSuggestsWithoutChangingAndUseThisPlanAddsIt() = runTest {
        library()
        t.taste.set(TasteRule(TasteKind.NEVER, TasteSubject.FOOD, "soy"))
        t.plan.addRecipe("chili", MONDAY.plusDays(1), DINNER, servings = 1.0)
        val before = read()
        val fill = t.suggester.fill(MONDAY, twice = false)!!
        assertThat(read()).isEqualTo(before)
        assertThat(fill.meals.map { it.title }).containsExactly("Salmon with rice", "Chicken curry")
        assertThat(fill.unfilled).contains(OpenMeal(MONDAY.plusDays(6), DINNER))
        // Something planned in the meantime stays, and a recipe that's gone is left out.
        t.plan.addOut(fill.meals.first().date, DINNER, "Eating out", null)
        val undo = t.plan.use(fill)!!
        assertThat(read().meals.filter { it.date == fill.meals.first().date }.map { it.title }).containsExactly("Eating out")
        assertThat(read().meals).hasSize(3)
        assertThat(read().cooks.first { it.title == fill.meals.last().title }.numbers.kcal).isNotNull()
        t.plan.undo(undo)
        assertThat(read().meals).hasSize(2)
    }

    @Test fun anotherRecipeForOneMealLeavesTheRestAlone() = runTest {
        library()
        val week = t.suggester.fill(MONDAY, twice = false)!!
        t.now++
        add("stew", "Beef stew", "500 g beef", "2 carrots")
        val turnedDown = week.meals[1]
        val again = t.suggester.another(MONDAY, twice = false, week, turnedDown, avoid = emptySet())!!
        assertThat(again.meals.first()).isEqualTo(week.meals.first())
        assertThat(again.meals[1].date).isEqualTo(turnedDown.date)
        assertThat(again.meals[1].title).isEqualTo("Beef stew")
        assertThat(again.cooks.map { it.id }).doesNotContain(turnedDown.cook!!.id)
        assertThat(again.meals.map { it.date }).containsNoDuplicates()
    }

    @Test fun aRecipePageHearsOnlyWhatWasFoundAndWhatWasNot() = runTest {
        library()
        assertThat(t.suggester.check("tofu").first()).isNull()
        t.taste.set(TasteRule(TasteKind.NEVER, TasteSubject.FOOD, "#SOY"))
        t.taste.set(TasteRule(TasteKind.NEVER, TasteSubject.FOOD, "#FISH"))
        val checked = t.suggester.check("tofu").first()!!
        assertThat(checked.check.never.map { it.rule.value }).containsExactly("#SOY")
        assertThat(checked.never.map { it.value }).containsExactly("#SOY", "#FISH")
        assertThat(t.suggester.ingredients("fish")).hasSize(2)
    }

    @Test fun belowTheLowestBudgetNothingIsSuggested() = runTest {
        library()
        t.settings.update { it.copy(planning = it.planning.copy(budgetKcal = 1_199.0)) }
        assertThat(t.suggester.fill(MONDAY, twice = true)).isNull()
        t.settings.update { it.copy(planning = it.planning.copy(budgetKcal = 1_200.0)) }
        assertThat(t.suggester.fill(MONDAY, twice = true)).isNotNull()
    }

    @Test fun recipesAreCheckedAgainAsTheyAndTheSettingsChange() = runTest {
        library()
        assertThat(t.suggester.checks.first()).isEmpty()
        t.settings.update { it.copy(planning = it.planning.copy(dietRule = DietRule.VEGETARIAN)) }
        assertThat(t.suggester.checks.first().filterValues { it.isOut }.keys).containsExactly("fish", "curry")
        t.now++
        add("fish", "Salmon with rice", "200 g rice")
        assertThat(t.suggester.checks.first().filterValues { it.isOut }.keys).containsExactly("curry")
    }

    @Test fun swapOptionsLeaveOutWhatsThereAndWhatsNeverUsed() = runTest {
        library()
        t.plan.addRecipe("fish", MONDAY, DINNER)
        t.taste.set(TasteRule(TasteKind.NEVER, TasteSubject.FOOD, "#SOY"))
        val options = t.suggester.swaps(read().meals.single())
        assertThat(options.map { it.recipe.id }).containsExactly("curry", "chili")
        t.plan.setSkipped(read().meals.single().id, true)
        t.plan.swap(read().meals.single().id, "curry")
        assertThat(read().meals.single().state).isEqualTo(PlanEntryState.PLANNED)
    }

    private companion object {
        val MONDAY: LocalDate = LocalDate.parse("2027-01-04")
    }
}
