package app.forkbook.core.domain.plan

import app.forkbook.core.model.CookState
import app.forkbook.core.model.FixedMeal
import app.forkbook.core.model.MealKind
import app.forkbook.core.model.MealNumbers
import app.forkbook.core.model.MealSlot
import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.Origin
import app.forkbook.core.model.PlanEntryKind
import app.forkbook.core.model.PlanEntryState
import app.forkbook.core.model.PlannedCook
import app.forkbook.core.model.PlannedMeal
import app.forkbook.core.model.RecipeSummary
import app.forkbook.core.model.WeekDays
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

/** 2027-01-04 is a Monday. */
private val MONDAY: LocalDate = LocalDate.parse("2027-01-04")

private fun recipe(id: String) = RecipeSummary(id, id, null, Origin.MANUAL, null, false, false, 30, 4.0, null, 0, null)

private fun cook(
    id: String,
    date: LocalDate = MONDAY,
    servings: Double = 1.0,
    kcal: Double? = 500.0,
    status: NutritionStatus = NutritionStatus.CALCULATED,
    estimated: Boolean = false,
) =
    PlannedCook(id, "r-$id", "Cook $id", date, servings, numbers = MealNumbers(kcal, 30.0, status = status, estimated = estimated), recipe = recipe("r-$id"))

private fun meal(cook: PlannedCook, date: LocalDate = cook.date, kind: MealKind = MealKind.DINNER, servings: Double = 1.0, id: String = "m-${cook.id}-$date-$kind") =
    PlannedMeal(id, date, kind, PlanEntryKind.COOK, cook.title, servings, cook = cook)

private val WORK_LUNCH = FixedMeal("lunch", "Work lunch", MealKind.LUNCH, WeekDays.WORKDAYS, 700.0)

class PlanMathTest {

    private val slots = MealSlot.defaults()

    private fun day(
        date: LocalDate,
        meals: List<PlannedMeal> = emptyList(),
        cooks: List<PlannedCook> = emptyList(),
        fixed: List<FixedMeal> = listOf(WORK_LUNCH),
        today: LocalDate = MONDAY,
    ) =
        PlanMath.days(date, 1, today, slots, fixed, meals, cooks).single()

    private fun room(date: LocalDate, budget: DayBudget, meals: List<PlannedMeal> = emptyList(), slots: List<MealSlot> = this.slots): MealRoom {
        val day = PlanMath.days(date, 1, MONDAY, slots, listOf(WORK_LUNCH), meals, emptyList()).single()
        return PlanMath.room(budget, slots, day.meals, day.open, MealKind.DINNER)
    }

    @Test
    fun `days are bits, Monday first`() {
        assertThat(WeekDays.WORKDAYS.days).containsExactly(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY).inOrder()
        assertThat(WeekDays.NONE.with(DayOfWeek.SUNDAY, true).bits).isEqualTo(64)
        assertThat(WeekDays.ALL.with(DayOfWeek.MONDAY, false)).isEqualTo(WeekDays(126))
        assertThat(WeekDays.NONE.isEmpty).isTrue()
    }

    @Test
    fun `a dinner after a work lunch gets what the budget leaves`() {
        // 2,000 − 700 (lunch) − 500 (breakfast, set aside) − 200 (snacks, set aside).
        assertThat(room(MONDAY, DayBudget(2000.0)).kcalMax).isWithin(0.01).of(600.0)
        // Saturday has no work lunch: 30 % is set aside for one.
        assertThat(room(MONDAY.plusDays(5), DayBudget(2000.0)).kcalMax).isWithin(0.01).of(700.0)
    }

    @Test
    fun `open meals share the room by weight, and a chosen one takes what it takes`() {
        val all = slots.map { it.copy(plannedDays = WeekDays.ALL) }
        val saturday = MONDAY.plusDays(5)
        assertThat(room(saturday, DayBudget(2000.0), slots = all).kcalMax).isWithin(0.01).of(700.0)
        val breakfast = meal(cook("b", saturday, kcal = 300.0), kind = MealKind.BREAKFAST)
        // 1,700 left for lunch, dinner and snacks (30 + 35 + 10).
        assertThat(room(saturday, DayBudget(2000.0), listOf(breakfast), all).kcalMax).isWithin(0.01).of(1700.0 * 35 / 75)
    }

    @Test
    fun `protein works the same way, as a minimum, and no budget gives no numbers`() {
        val saturday = MONDAY.plusDays(5)
        assertThat(room(saturday, DayBudget(proteinG = 100.0))).isEqualTo(MealRoom(null, 35.0))
        assertThat(room(saturday, DayBudget())).isEqualTo(MealRoom(null, null))
        // The work lunch has no protein number, so its share is set aside, not counted as 0.
        assertThat(room(MONDAY, DayBudget(proteinG = 100.0)).proteinMinG).isWithin(0.01).of(35.0)
    }

    @Test
    fun `a day over its budget leaves no room, never less than none`() {
        val big = meal(cook("big", kcal = 2500.0), kind = MealKind.BREAKFAST)
        assertThat(room(MONDAY, DayBudget(2000.0), listOf(big)).kcalMax).isEqualTo(0.0)
    }

    @Test
    fun `replacing a meal doesn't count it against itself`() {
        val dinner = meal(cook("d", kcal = 900.0))
        val day = day(MONDAY, listOf(dinner))
        assertThat(PlanMath.room(DayBudget(2000.0), slots, day.meals, day.open, MealKind.DINNER, without = dinner.id).kcalMax).isWithin(0.01).of(600.0)
    }

    @Test
    fun `a total says how far it can be trusted and which meals it leaves out`() {
        val exact = day(MONDAY, listOf(meal(cook("a", servings = 4.0), servings = 1.5)), fixed = emptyList())
        assertThat(exact.total.kcal).isEqualTo(750.0)
        assertThat(exact.total.proteinG).isEqualTo(45.0)
        assertThat(exact.total.kind).isEqualTo(TotalKind.EXACT)
        assertThat(exact.total.notCounted).containsExactly(MealKind.BREAKFAST, MealKind.LUNCH, MealKind.SNACK).inOrder()

        val withLunch = day(MONDAY, listOf(meal(cook("a"))))
        assertThat(withLunch.total.kcal).isEqualTo(1200.0)
        assertThat(withLunch.total.kind).isEqualTo(TotalKind.ESTIMATE)
        // The work lunch has no protein number, so the day's protein is only what the dinner brings.
        assertThat(withLunch.total.proteinKind).isEqualTo(TotalKind.AT_LEAST)

        val partial = day(MONDAY, listOf(meal(cook("a", status = NutritionStatus.PARTIAL))))
        assertThat(partial.total.kind).isEqualTo(TotalKind.AT_LEAST)
    }

    @Test
    fun `a meal with no number is named, never counted as 0`() {
        val day = day(MONDAY, listOf(meal(cook("a", kcal = null))), fixed = emptyList())
        assertThat(day.total.kcal).isNull()
        assertThat(day.total.notCounted).contains(MealKind.DINNER)
        val out = PlannedMeal("o", MONDAY, MealKind.DINNER, PlanEntryKind.OUT, "", typed = null)
        assertThat(PlanMath.total(listOf(out)).notCounted).contains(MealKind.DINNER)
    }

    @Test
    fun `skipped meals don't count`() {
        val day = day(MONDAY, listOf(meal(cook("a")).copy(state = PlanEntryState.SKIPPED)), fixed = emptyList())
        assertThat(day.total.kcal).isNull()
        assertThat(day.open).isEmpty()
    }

    @Test
    fun `a fixed meal shows on its days, unless that day's was changed, and never on a day gone by`() {
        assertThat(day(MONDAY).meals.single().title).isEqualTo("Work lunch")
        assertThat(day(MONDAY.plusDays(5)).meals).isEmpty()
        val off = WORK_LUNCH.on(MONDAY).copy(state = PlanEntryState.SKIPPED)
        assertThat(day(MONDAY, listOf(off)).meals).containsExactly(off)
        assertThat(day(MONDAY, today = MONDAY.plusDays(1)).meals).isEmpty()
    }

    @Test
    fun `an empty planned meal is open, and food cooked for other days is a batch`() {
        assertThat(day(MONDAY).open).containsExactly(MealKind.DINNER)
        val batch = cook("prep", servings = 6.0)
        val day = day(MONDAY, listOf(meal(batch, MONDAY.plusDays(1))), listOf(batch))
        assertThat(day.batches).containsExactly(batch)
        assertThat(day.open).containsExactly(MealKind.DINNER)
    }

    @Test
    fun `fixed meals that leave a tiny dinner are noticed`() {
        assertThat(PlanMath.leavesTooLittle(DayBudget(2000.0), slots, listOf(WORK_LUNCH), MONDAY)).isFalse()
        assertThat(PlanMath.leavesTooLittle(DayBudget(1500.0), slots, listOf(WORK_LUNCH), MONDAY)).isTrue()
        assertThat(PlanMath.leavesTooLittle(DayBudget(), slots, listOf(WORK_LUNCH), MONDAY)).isFalse()
    }

    @Test
    fun `the budget floors are Forkcast's`() {
        assertThat(listOf(null, 1500.0, 1499.0).map(BudgetFloor::warns)).containsExactly(false, false, true).inOrder()
        assertThat(listOf(null, 1200.0, 1199.0).map(BudgetFloor::plansByItself)).containsExactly(true, true, false).inOrder()
    }
}

class LeftoversTest {

    @Test
    fun `cook four, eat one, three are left`() {
        val chili = cook("chili", servings = 4.0)
        assertThat(Leftovers.of(chili, listOf(meal(chili)))).isEqualTo(3.0)
        assertThat(Leftovers.of(chili.copy(goneServings = 2.5), listOf(meal(chili)))).isEqualTo(0.5)
        // More planned than cooked: none left, never fewer.
        assertThat(Leftovers.of(cook("one"), listOf(meal(cook("one"), servings = 2.0)))).isEqualTo(0.0)
    }

    @Test
    fun `the list leaves out finished and skipped cooks, and a day only offers what's cooked by then`() {
        val chili = cook("chili", MONDAY, servings = 4.0)
        val soup = cook("soup", MONDAY.plusDays(2), servings = 2.0)
        val eaten = cook("eaten")
        val skipped = cook("skipped", servings = 4.0).copy(state = CookState.SKIPPED)
        val left = Leftovers.list(listOf(soup, chili, eaten, skipped), listOf(meal(chili), meal(eaten)))
        assertThat(left.map { it.cook.id to it.servings }).containsExactly("chili" to 3.0, "soup" to 2.0).inOrder()
        assertThat(Leftovers.on(MONDAY.plusDays(1), left).map { it.cook.id }).containsExactly("chili")
    }

    @Test
    fun `the first meal on the cooking day is the one it's made for`() {
        val chili = cook("chili", servings = 4.0)
        val lunch = meal(chili, kind = MealKind.LUNCH)
        val dinner = meal(chili)
        val tuesday = meal(chili, MONDAY.plusDays(1))
        val all = listOf(dinner, lunch, tuesday)
        assertThat(all.filter { Leftovers.isFirst(it, all) }).containsExactly(lunch)
    }

    @Test
    fun `moving a cook names the leftovers it would come after`() {
        val chili = cook("chili", servings = 4.0)
        val first = meal(chili)
        val tuesday = meal(chili, MONDAY.plusDays(1))
        val friday = meal(chili, MONDAY.plusDays(4))
        assertThat(Leftovers.before(MONDAY.plusDays(2), chili, listOf(first, tuesday, friday), moving = first.id)).containsExactly(tuesday)
    }
}

class PlanShoppingTest {
    private val weekStart: (LocalDate) -> LocalDate = { it.minusDays(it.dayOfWeek.value - 1L) }

    @Test
    fun `adding a week takes what's ahead, planned and not on the list`() {
        val past = cook("past", MONDAY)
        val done = cook("done", MONDAY.plusDays(2)).copy(state = CookState.COOKED)
        val deleted = cook("deleted", MONDAY.plusDays(2)).copy(recipe = null)
        val listed = cook("listed", MONDAY.plusDays(3))
        val next = cook("next", MONDAY.plusDays(3))
        val cooks = listOf(past, done, deleted, next).map { ShoppedCook(it, null) } + ShoppedCook(listed, 1.0)
        assertThat(PlanShopping.toAdd(cooks, MONDAY.plusDays(1), MONDAY, MONDAY.plusDays(6))).containsExactly(next)
    }

    @Test
    fun `changes are new meals in a shopped week, other servings, and meals taken off`() {
        val listed = cook("listed", servings = 6.0)
        val added = cook("added", MONDAY.plusDays(2))
        val nextWeek = cook("nextWeek", MONDAY.plusDays(8))
        val cooks = listOf(ShoppedCook(listed, 4.0), ShoppedCook(added, null), ShoppedCook(nextWeek, null))
        val onList = listOf(CookOnList("listed", "Cook listed", true), CookOnList("gone", "Soup", true), CookOnList("bought", "Stew", false))
        val changes = PlanShopping.changes(cooks, onList, MONDAY, weekStart)
        assertThat(changes.add).containsExactly(added)
        assertThat(changes.resize).containsExactly(listed)
        assertThat(changes.remove.map { it.cookId }).containsExactly("gone")
    }

    @Test
    fun `nothing on the list from the plan means nothing to say, and neither does a list in step`() {
        val a = cook("a")
        assertThat(PlanShopping.changes(listOf(ShoppedCook(a, null)), emptyList(), MONDAY, weekStart).isEmpty).isTrue()
        assertThat(PlanShopping.changes(listOf(ShoppedCook(a, 1.0)), listOf(CookOnList("a", "a", true)), MONDAY, weekStart).isEmpty).isTrue()
        // Taken off the list by the user: not offered again.
        assertThat(PlanShopping.changes(listOf(ShoppedCook(a.copy(servings = 3.0), 1.0)), emptyList(), MONDAY, weekStart).isEmpty).isTrue()
    }
}

class PlanCopyTest {
    private var n = 0
    private val ids = { "new${n++}" }

    @Test
    fun `last week comes back seven days later, with its leftovers`() {
        val chili = cook("chili", servings = 4.0).copy(state = CookState.COOKED, goneServings = 1.0)
        val out = PlannedMeal("o", MONDAY.plusDays(4), MealKind.DINNER, PlanEntryKind.OUT, "", typed = MealNumbers(800.0, estimated = true))
        val meals = listOf(meal(chili), meal(chili, MONDAY.plusDays(1)), out, WORK_LUNCH.on(MONDAY))
        val copy = PlanCopy.week(MONDAY, MONDAY.plusDays(7), listOf(chili), meals, emptyList(), ids)
        val made = copy.cooks.single()
        assertThat(listOf(made.date, made.servings, made.goneServings, made.state)).containsExactly(MONDAY.plusDays(7), 4.0, 0.0, CookState.PLANNED).inOrder()
        assertThat(copy.meals.map { it.date }).containsExactly(MONDAY.plusDays(7), MONDAY.plusDays(8), MONDAY.plusDays(11)).inOrder()
        assertThat(copy.meals.mapNotNull { it.cook }.toSet()).containsExactly(made)
    }

    @Test
    fun `meals already planned, days gone by and deleted recipes stay out`() {
        val monday = cook("monday")
        val tuesday = cook("tuesday", MONDAY.plusDays(1))
        val wednesday = cook("wednesday", MONDAY.plusDays(2))
        val deleted = cook("deleted", MONDAY.plusDays(3)).copy(recipe = null)
        val cooks = listOf(monday, tuesday, wednesday, deleted)
        val taken = listOf(meal(cook("x", MONDAY.plusDays(8))))
        val copy = PlanCopy.week(MONDAY, MONDAY.plusDays(8), cooks, cooks.map { meal(it) }, taken, ids)
        assertThat(copy.cooks.map { it.title }).containsExactly("Cook wednesday")
        assertThat(copy.meals).hasSize(1)
    }
}
