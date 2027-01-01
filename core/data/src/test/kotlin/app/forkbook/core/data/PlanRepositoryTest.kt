package app.forkbook.core.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.plan.CookNutrition
import app.forkbook.core.data.plan.PlanData
import app.forkbook.core.domain.plan.Leftovers
import app.forkbook.core.domain.plan.MealPrep
import app.forkbook.core.domain.plan.PlanShopping
import app.forkbook.core.domain.plan.PlanShoppingChanges
import app.forkbook.core.domain.plan.Stored
import app.forkbook.core.model.CookState
import app.forkbook.core.model.FixedMeal
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.MealKind.BREAKFAST
import app.forkbook.core.model.MealKind.DINNER
import app.forkbook.core.model.MealKind.LUNCH
import app.forkbook.core.model.MealStorage
import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.PlanEntryKind
import app.forkbook.core.model.PlanEntryState
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.Step
import app.forkbook.core.model.WeekDays
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId

/** The meal plan in the database (PLAN-3 to PLAN-7). */
@RunWith(AndroidJUnit4::class)
class PlanRepositoryTest {
    private val t = TestDb()
    private val plan = t.plan

    @Before fun monday() = on(MONDAY)

    @After fun close() = t.close()

    private fun on(day: LocalDate) {
        t.now = day.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    private suspend fun add(id: String, vararg lines: String = arrayOf("200 g flour"), servings: Double = 4.0) = t.repository.save(
        Recipe(id, "Recipe $id", servings = servings, ingredients = lines.mapIndexed { i, l -> Ingredient("$id-$i", l) }, steps = listOf(Step("$id-s", "Cook."))),
    )

    private suspend fun read(from: LocalDate = MONDAY) = plan.read(from)

    private fun PlanData.left() = Leftovers.list(cooks, meals).map { it.servings }

    /** Everything stored, without edit times. */
    private suspend fun stored() = read(MONDAY.minusYears(1))

    @Test fun aRecipeIsCookedOnceAndTheRestIsLeftOver() = runTest {
        add("a")
        plan.addRecipe("a", MONDAY, DINNER)
        val first = read()
        assertThat(first.cooks.single().servings).isEqualTo(4.0)
        assertThat(first.left()).containsExactly(3.0)
        plan.addLeftover(first.cooks.single().id, TUESDAY, LUNCH)
        assertThat(read().left()).containsExactly(2.0)
        // Each meal counts only its own serving, at the recipe's numbers.
        val kcal = t.repository.get("a")!!.let { t.nutrition.calculate(it, t.nutrition.foodsFor(it)) }.let(t.nutrition::summary).kcalPerServing!!
        assertThat(read().days(MONDAY, 2, MONDAY).map { it.total.kcal }).containsExactly(kcal, kcal)
        // Nothing can be eaten before it's cooked, and no more than there is.
        assertThat(plan.addLeftover(first.cooks.single().id, MONDAY.minusDays(1), DINNER)).isNull()
        plan.addLeftover(first.cooks.single().id, TUESDAY, DINNER, servings = 5.0)
        assertThat(read().left()).isEmpty()
        assertThat(plan.addLeftover(first.cooks.single().id, TUESDAY, BREAKFAST)).isNull()
    }

    /** "Cook ahead" (PLAN-12): one serving a day as far as they go, and the batch's own servings and day. */
    @Test fun aBatchSpreadsOverDaysAndCanBeChanged() = runTest {
        add("a")
        val days = listOf(5L, 1L, 2L, 3L, 4L).map { MONDAY.plusDays(it) }
        val undo = plan.addAhead("a", MONDAY, 4.0, days, DINNER)!!
        val cook = read().cooks.single()
        assertThat(read().meals.map { it.date }).containsExactlyElementsIn((1L..4L).map { MONDAY.plusDays(it) }).inOrder()
        assertThat(read().days(MONDAY, 1, MONDAY).single().batches).containsExactly(cook)
        assertThat(MealPrep.stored(cook, read().meals)).isEqualTo(Stored(3.0, 1.0))

        plan.setCooked(cook.id, 6.0)
        plan.addLeftovers(cook.id, listOf(MONDAY.plusDays(6), MONDAY.plusDays(5), MONDAY.minusDays(1)), LUNCH)
        assertThat(read().left()).isEmpty()
        plan.setCooked(cook.id, 2.0)
        assertThat(read().cooks.single().servings).isEqualTo(6.0)

        val before = stored()
        val moved = plan.moveCook(cook.id, MONDAY.plusDays(2))!!
        assertThat(read().meals.first().date).isEqualTo(MONDAY.plusDays(2))
        plan.undo(moved)
        assertThat(stored()).isEqualTo(before)
        plan.undo(undo)
        assertThat(read().cooks).isEmpty()
    }

    @Test fun aServingWaitsWhereTheUserSaysUntilItsDayChanges() = runTest {
        add("a")
        plan.addAhead("a", MONDAY, 4.0, listOf(TUESDAY), DINNER)
        val id = read().meals.single().id
        plan.setStorage(id, MealStorage.FREEZER)
        assertThat(read().meals.single().storage).isEqualTo(MealStorage.FREEZER)
        plan.move(id, TUESDAY, LUNCH)
        assertThat(read().meals.single().storage).isEqualTo(MealStorage.FREEZER)
        // What the days say anyway isn't kept.
        plan.setStorage(id, MealStorage.FRIDGE)
        assertThat(read().meals.single().storage).isNull()
        plan.setStorage(id, MealStorage.FREEZER)
        plan.move(id, MONDAY.plusDays(2), LUNCH)
        assertThat(read().meals.single().storage).isNull()
    }

    @Test fun servingsNeverGoUnderWhatsPlanned() = runTest {
        add("a")
        plan.addRecipe("a", MONDAY, DINNER)
        val cook = read().cooks.single()
        plan.addLeftover(cook.id, TUESDAY, DINNER)
        plan.markGone(cook.id, 1.0)
        plan.setServings(read().meals.first().id, cooked = 1.0, mine = 1.5)
        assertThat(read().cooks.single().servings).isEqualTo(3.5)
        assertThat(read().left()).isEmpty()
    }

    @Test fun movingTheMealACookIsForMovesTheCook() = runTest {
        add("a")
        plan.addRecipe("a", MONDAY, DINNER)
        val cook = read().cooks.single()
        plan.addLeftover(cook.id, TUESDAY, LUNCH)
        plan.addLeftover(cook.id, MONDAY.plusDays(3), LUNCH)
        val before = stored()
        val dinner = before.meals.first()
        val undo = plan.move(dinner.id, MONDAY.plusDays(2), DINNER)!!
        val moved = read()
        assertThat(moved.cooks.single().date).isEqualTo(MONDAY.plusDays(2))
        // Tuesday's lunch would have come before it was cooked.
        assertThat(moved.meals.map { it.date }).containsExactly(MONDAY.plusDays(2), MONDAY.plusDays(3)).inOrder()
        // Leftovers can't go before their cook either.
        assertThat(plan.move(moved.meals.last().id, TUESDAY, LUNCH)).isNull()
        plan.undo(undo)
        assertThat(stored()).isEqualTo(before)
    }

    @Test fun takingAMealOffLeavesWhatOthersEat() = runTest {
        add("a")
        plan.addRecipe("a", MONDAY, DINNER)
        val cook = read().cooks.single()
        plan.addLeftover(cook.id, TUESDAY, DINNER)
        val before = stored()
        val dinner = before.meals.first()

        val one = plan.remove(dinner.id)!!
        assertThat(read().cooks).hasSize(1)
        assertThat(read().days(MONDAY, 1, MONDAY).single().batches).hasSize(1)
        plan.undo(one)
        val all = plan.remove(dinner.id, withRest = true)!!
        assertThat(read()).isEqualTo(PlanData())
        plan.undo(all)
        assertThat(stored()).isEqualTo(before)
        // The last meal takes its cook with it.
        plan.remove(before.meals.last().id)
        plan.remove(dinner.id)
        assertThat(read().cooks).isEmpty()
    }

    @Test fun aSkippedMealGivesItsServingsBack() = runTest {
        add("a", servings = 1.0)
        plan.addRecipe("a", MONDAY, DINNER)
        val meal = read().meals.single()
        plan.setSkipped(meal.id, true)
        assertThat(read().cooks.single().state).isEqualTo(CookState.SKIPPED)
        assertThat(read().days(MONDAY, 1, MONDAY).single().total.kcal).isNull()
        plan.setSkipped(meal.id, false)
        assertThat(read().cooks.single().state).isEqualTo(CookState.PLANNED)
    }

    @Test fun numbersFollowTheRecipeUntilItsCooked() = runTest {
        add("a")
        plan.addRecipe("a", MONDAY, DINNER)
        plan.addRecipe("a", TUESDAY, DINNER)
        val before = read().meals.first().numbers.kcal!!
        t.cooking.markCooked("a", null)
        add("a", "400 g flour")
        val (cooked, planned) = read().cooks.sortedBy { it.date }
        assertThat(cooked.state).isEqualTo(CookState.COOKED)
        assertThat(cooked.numbers.kcal!!).isWithin(0.001).of(before)
        assertThat(planned.state).isEqualTo(CookState.PLANNED)
        assertThat(planned.numbers.kcal!!).isWithin(0.001).of(before * 2)

        // Tuesday passes without being cooked: its numbers are kept too, and the recipe can go.
        on(MONDAY.plusDays(2))
        t.planUpkeep.settle()
        t.repository.delete("a")
        val kept = read().cooks.last()
        assertThat(kept.recipe).isNull()
        assertThat(kept.title).isEqualTo("Recipe a")
        assertThat(kept.numbers.kcal!!).isWithin(0.001).of(before * 2)
        assertThat(kept.numbers.status).isEqualTo(NutritionStatus.CALCULATED)
        // Every nutrient is there, under the names Forkcast uses.
        val row = t.db.planDao().cooks().first { it.id == kept.id }
        assertThat(CookNutrition.decode(row.nutritionJson!!)!!.perServing.keys).containsAtLeast("ENERGY_KCAL", "PROTEIN_G", "FIBER_G")
    }

    @Test fun markAsCookedCountsLikeDoneCookingAndUndoes() = runTest {
        add("a")
        plan.addRecipe("a", MONDAY, DINNER)
        plan.addRecipe("a", MONDAY, LUNCH)
        val before = stored()
        val undo = plan.markCooked(before.cooks.first().id)!!
        // Only the one asked for, though both are planned for today.
        assertThat(read().cooks.map { it.state }).containsExactly(CookState.COOKED, CookState.PLANNED)
        assertThat(t.repository.get("a")!!.timesCooked).isEqualTo(1)
        plan.undo(undo)
        assertThat(stored()).isEqualTo(before)
        assertThat(t.repository.get("a")!!.timesCooked).isEqualTo(0)
        assertThat(t.repository.get("a")!!.lastCookedAt).isNull()
        assertThat(t.db.backupDao().tasteSignals()).isEmpty()
    }

    @Test fun fixedMealsAreStoredAsTheirDaysPass() = runTest {
        val id = t.planSetup.saveFixed(FixedMeal("", "Work lunch", LUNCH, WeekDays.WORKDAYS, 700.0))
        // Worked out, not stored: today and the days ahead, never the days before it was set.
        assertThat(read().meals).isEmpty()
        assertThat(read().days(MONDAY, 7, MONDAY).count { it.total.kcal == 700.0 }).isEqualTo(5)
        val friday = read().days(MONDAY, 7, MONDAY)[4].meals.single()
        plan.setFixedOff(friday, true)

        on(MONDAY.plusDays(3))
        t.planSetup.saveFixed(FixedMeal(id, "Work lunch", LUNCH, WeekDays.WORKDAYS, 800.0))
        t.planUpkeep.settle()
        val days = read().days(MONDAY, 7, MONDAY.plusDays(3))
        assertThat(days.map { it.total.kcal }).containsExactly(700.0, 700.0, 700.0, 800.0, null, null, null).inOrder()
        plan.setFixedOff(days[4].meals.single(), false)
        assertThat(read().days(MONDAY, 7, MONDAY.plusDays(3))[4].total.kcal).isEqualTo(700.0)

        t.planSetup.deleteFixed(id)
        assertThat(read().days(MONDAY, 7, MONDAY.plusDays(3)).count { it.total.kcal != null }).isEqualTo(4)
        assertThat(read().meals.map { it.kind }.distinct()).containsExactly(PlanEntryKind.FIXED)
    }

    @Test fun lastWeekCopiesIntoTheEmptyMeals() = runTest {
        add("a")
        add("b")
        plan.addRecipe("a", MONDAY, DINNER)
        plan.addLeftover(read().cooks.single().id, TUESDAY, DINNER)
        plan.addOut(MONDAY.plusDays(4), DINNER, "Pizza place", 900.0)
        on(MONDAY.plusDays(7))
        plan.addRecipe("b", MONDAY.plusDays(11), DINNER)
        val undo = plan.copyLastWeek(MONDAY.plusDays(7))!!
        val next = read(MONDAY.plusDays(7))
        assertThat(next.meals.map { it.title to it.date }).containsExactly(
            "Recipe a" to MONDAY.plusDays(7), "Recipe a" to MONDAY.plusDays(8), "Recipe b" to MONDAY.plusDays(11),
        ).inOrder()
        assertThat(next.meals.take(2).map { it.cook!!.id }.distinct()).hasSize(1)
        plan.undo(undo)
        assertThat(read(MONDAY.plusDays(7)).meals).hasSize(1)
    }

    @Test fun clearingAWeekKeepsWhatsPassedAndCooked() = runTest {
        add("a")
        plan.addRecipe("a", MONDAY, DINNER)
        plan.addRecipe("a", TUESDAY, DINNER)
        plan.addRecipe("a", MONDAY.plusDays(2), DINNER)
        plan.addOut(MONDAY.plusDays(3), DINNER, "Eating out", null)
        on(TUESDAY)
        t.cooking.markCooked("a", null)
        val cooked = read().cooks.first { it.state == CookState.COOKED }
        plan.addLeftover(cooked.id, MONDAY.plusDays(4), LUNCH)
        val before = stored()
        val undo = plan.clearWeek(MONDAY)!!
        assertThat(read().cooks.map { it.date }).containsExactly(MONDAY, TUESDAY)
        // Yesterday's meal stays. Today's goes, and what was cooked is left over.
        assertThat(read().meals.map { it.date }).containsExactly(MONDAY)
        plan.undo(undo)
        assertThat(stored()).isEqualTo(before)
        assertThat(plan.clearWeek(MONDAY.plusDays(14))).isNull()
    }

    @Test fun theShoppingListFollowsThePlanWhenAsked() = runTest {
        add("a", "200 g flour", "2 eggs", "salt to taste")
        add("b", "1 onion")
        plan.addRecipe("a", TUESDAY, DINNER)
        suspend fun changes(): PlanShoppingChanges =
            PlanShopping.changes(read().shoppedCooks, t.planShopping.onList.first(), MONDAY) { MONDAY }
        assertThat(changes().isEmpty).isTrue()
        t.planShopping.add(read().cooks, emptyList())
        assertThat(t.shopping.items.first().map { it.text }).containsExactly("200 g flour", "2 eggs")
        assertThat(changes().isEmpty).isTrue()

        // Twice as much, and another recipe in the same week.
        val a = read().meals.single()
        plan.setServings(a.id, cooked = 8.0, mine = 1.0)
        plan.addRecipe("b", TUESDAY, LUNCH)
        t.shopping.setChecked(listOf(t.shopping.items.first().first { it.text == "2 eggs" }.id), true)
        assertThat(changes().resize.map { it.title }).containsExactly("Recipe a")
        assertThat(changes().add.map { it.title }).containsExactly("Recipe b")
        val undo = t.planShopping.apply(changes(), emptyList())
        assertThat(t.shopping.items.first().map { it.text to it.scale }).containsExactly("200 g flour" to 2.0, "2 eggs" to 1.0, "1 onion" to 1.0)
        assertThat(changes().isEmpty).isTrue()
        t.planShopping.undo(undo)
        assertThat(t.shopping.items.first().map { it.text to it.scale }).containsExactly("200 g flour" to 1.0, "2 eggs" to 1.0)
        assertThat(changes().isEmpty).isFalse()

        t.planShopping.dismiss(changes())
        assertThat(changes().isEmpty).isTrue()
        // Off the plan: what isn't ticked goes, and what's bought stays.
        plan.remove(a.id)
        assertThat(changes().remove.single().title).isEqualTo("Recipe a")
        t.planShopping.apply(changes(), emptyList())
        assertThat(t.shopping.items.first().map { it.text }).containsExactly("2 eggs")
        assertThat(changes().isEmpty).isTrue()
    }

    @Test fun anEditThatChangesNothingHasNoUndo() = runTest {
        assertThat(plan.addRecipe("missing", MONDAY, DINNER)).isNull()
        assertThat(plan.remove("missing")).isNull()
        assertThat(plan.copyLastWeek(MONDAY)).isNull()
        assertThat(plan.markCooked("missing")).isNull()
    }

    @Test fun aPlanIsReadAgainWhenItsRecipeChanges() = runTest {
        add("a")
        plan.addRecipe("a", MONDAY, DINNER)
        assertThat(plan.observe(MONDAY).first().meals.single().title).isEqualTo("Recipe a")
        t.repository.save(t.repository.get("a")!!.copy(title = "Renamed"))
        assertThat(plan.observe(MONDAY).first().meals.single().title).isEqualTo("Renamed")
        assertThat(plan.observe(MONDAY).first().meals.single().state).isEqualTo(PlanEntryState.PLANNED)
    }

    private companion object {
        val MONDAY: LocalDate = LocalDate.parse("2027-01-04")
        val TUESDAY: LocalDate = MONDAY.plusDays(1)
    }
}
