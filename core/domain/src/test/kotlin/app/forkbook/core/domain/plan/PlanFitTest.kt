package app.forkbook.core.domain.plan

import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.Origin
import app.forkbook.core.model.Rating
import app.forkbook.core.model.RecipeSummary
import app.forkbook.core.model.WeekDays
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Locale

class PlanFitTest {
    private fun recipe(id: String, kcal: Double?, protein: Double? = 30.0, status: NutritionStatus = NutritionStatus.CALCULATED, rating: Rating? = null) =
        RecipeSummary(id, id, null, Origin.MANUAL, null, false, false, null, 2.0, null, 0, null, kcal, protein, nutritionStatus = status, rating = rating)

    @Test fun whatFitsComesFirstLovedFirst() {
        val choices = PlanFit.choices(
            listOf(
                recipe("big", 900.0),
                recipe("fits", 500.0),
                recipe("disliked", 400.0, rating = Rating.NOT_AGAIN),
                recipe("loved", 600.0, rating = Rating.LOVED),
                recipe("partly", 300.0, status = NutritionStatus.PARTIAL),
                recipe("unknown", null, null, NutritionStatus.UNAVAILABLE),
                recipe("little protein", 300.0, 5.0),
            ),
            MealRoom(600.0, 20.0),
        )
        assertThat(choices.fits.map { it.id }).containsExactly("loved", "fits", "disliked").inOrder()
        assertThat(choices.others.map { it.id }).containsExactly("little protein", "big", "partly", "unknown").inOrder()
    }

    @Test fun roomIsRoundedDownAndStaysEmptyWhenItIs() {
        assertThat(MealRoom(637.0, 42.0).rounded()).isEqualTo(MealRoom(630.0, 40.0))
        assertThat(MealRoom(null, null).rounded()).isEqualTo(MealRoom(null, null))
    }

    @Test fun withNoBudgetNothingIsSaidToFit() {
        assertThat(PlanFit.choices(listOf(recipe("a", 500.0)), MealRoom(null, null)).fits).isEmpty()
        // A lower bound already over the protein is enough.
        assertThat(PlanFit.fits(recipe("a", 500.0, status = NutritionStatus.PARTIAL), MealRoom(null, 20.0))).isTrue()
    }

    @Test fun weeksStartWhereTheRegionSays() {
        val wednesday = LocalDate.parse("2027-01-06")
        assertThat(PlanWeeks.start(wednesday, Locale.US)).isEqualTo(LocalDate.parse("2027-01-03"))
        assertThat(PlanWeeks.start(wednesday, Locale.GERMANY)).isEqualTo(LocalDate.parse("2027-01-04"))
        assertThat(PlanWeeks.start(LocalDate.parse("2027-01-04"), Locale.GERMANY)).isEqualTo(LocalDate.parse("2027-01-04"))
        assertThat(PlanWeeks.days(Locale.US).first()).isEqualTo(DayOfWeek.SUNDAY)
    }

    @Test fun daysInARowReadAsARange() {
        assertThat(PlanWeeks.range(WeekDays.WORKDAYS, Locale.US)).isEqualTo(DayOfWeek.MONDAY to DayOfWeek.FRIDAY)
        val long = WeekDays.NONE.with(DayOfWeek.SATURDAY, true).with(DayOfWeek.SUNDAY, true).with(DayOfWeek.MONDAY, true)
        assertThat(PlanWeeks.range(long, Locale.GERMANY)).isEqualTo(DayOfWeek.SATURDAY to DayOfWeek.MONDAY)
        assertThat(PlanWeeks.range(WeekDays.ALL, Locale.US)).isNull()
        assertThat(PlanWeeks.range(WeekDays.NONE.with(DayOfWeek.MONDAY, true).with(DayOfWeek.TUESDAY, true), Locale.US)).isNull()
        assertThat(PlanWeeks.range(WeekDays.WORKDAYS.with(DayOfWeek.WEDNESDAY, false), Locale.US)).isNull()
    }
}
