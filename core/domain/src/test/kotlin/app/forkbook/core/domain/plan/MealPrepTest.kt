package app.forkbook.core.domain.plan

import app.forkbook.core.model.CookState
import app.forkbook.core.model.MealKind
import app.forkbook.core.model.MealStorage
import app.forkbook.core.model.PlanEntryKind
import app.forkbook.core.model.PlanEntryState
import app.forkbook.core.model.PlannedCook
import app.forkbook.core.model.PlannedMeal
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate

class MealPrepTest {
    private val sunday = LocalDate.parse("2027-01-03")
    private val chili = PlannedCook("chili", "r", "Chili", sunday, 6.0)

    private fun meal(day: Long, servings: Double = 1.0, storage: MealStorage? = null, state: PlanEntryState = PlanEntryState.PLANNED, kind: MealKind = MealKind.DINNER) =
        PlannedMeal("m$day$kind", sunday.plusDays(day), kind, PlanEntryKind.COOK, "Chili", servings, state, chili, storage = storage)

    @Test
    fun `three days in the fridge, later in the freezer, and nowhere on the day it is cooked`() {
        assertThat((0L..5L).map { MealPrep.storage(meal(it)) }).containsExactly(
            null, MealStorage.FRIDGE, MealStorage.FRIDGE, MealStorage.FRIDGE, MealStorage.FREEZER, MealStorage.FREEZER,
        ).inOrder()
    }

    @Test
    fun `the user's choice wins, with a note past the guidance`() {
        assertThat(MealPrep.storage(meal(1, storage = MealStorage.FREEZER))).isEqualTo(MealStorage.FREEZER)
        assertThat(MealPrep.storage(meal(0, storage = MealStorage.FREEZER))).isNull()
        assertThat(MealPrep.tooLong(meal(4, storage = MealStorage.FRIDGE))).isFalse()
        assertThat(MealPrep.tooLong(meal(5, storage = MealStorage.FRIDGE))).isTrue()
        assertThat(MealPrep.tooLong(meal(5))).isFalse()
    }

    @Test
    fun `a cook's servings are split between fridge and freezer, without the skipped ones`() {
        val meals = listOf(meal(0), meal(1, 1.5), meal(2), meal(3, state = PlanEntryState.SKIPPED), meal(5, 2.0))
        assertThat(MealPrep.stored(chili, meals)).isEqualTo(Stored(fridge = 2.5, freezer = 2.0))
    }

    @Test
    fun `days are suggested after the cook, on open meals only, one serving each`() {
        val days = (0L..13L).map { sunday.plusDays(it) }
        val open = { date: LocalDate -> date != sunday.plusDays(2) }
        assertThat(MealPrep.suggest(sunday, days, MealPrep.daysFor(3.5), open)).containsExactly(sunday.plusDays(1), sunday.plusDays(3), sunday.plusDays(4)).inOrder()
        assertThat(MealPrep.suggest(sunday, days, 3) { false }).isEmpty()
    }

    @Test
    fun `a prep day is for what makes more than the day eats`() {
        val small = chili.copy(id = "small", servings = 1.0)
        val done = chili.copy(id = "done", state = CookState.COOKED)
        val later = chili.copy(id = "later", date = sunday.plusDays(1))
        val eaten = meal(0).copy(id = "s", cook = small)
        assertThat(MealPrep.toPrepare(sunday, listOf(chili, small, done, later), listOf(meal(0), eaten))).containsExactly(chili)
    }

    @Test
    fun `the freezer's meals of a day, by meal`() {
        val meals = listOf(meal(5), meal(5, kind = MealKind.LUNCH), meal(4, storage = MealStorage.FRIDGE), meal(5, state = PlanEntryState.SKIPPED, kind = MealKind.SNACK))
        assertThat(MealPrep.fromFreezer(sunday.plusDays(5), meals).map { it.meal }).containsExactly(MealKind.LUNCH, MealKind.DINNER).inOrder()
        assertThat(MealPrep.fromFreezer(sunday.plusDays(4), meals)).isEmpty()
    }

    @Test
    fun `the next reminder wraps to tomorrow, and a late one still counts for a while`() {
        assertThat(ReminderRules.minutesUntilNext(12 * 60, listOf(10 * 60, 20 * 60))).isEqualTo(8 * 60)
        assertThat(ReminderRules.minutesUntilNext(21 * 60, listOf(10 * 60, 20 * 60))).isEqualTo(13 * 60)
        assertThat(ReminderRules.minutesUntilNext(600, listOf(600))).isEqualTo(24 * 60)
        assertThat(ReminderRules.minutesUntilNext(600, emptyList())).isNull()
        assertThat(listOf(599, 600, 645, 646).map { ReminderRules.isDue(it, 600) }).containsExactly(false, true, true, false).inOrder()
    }
}
