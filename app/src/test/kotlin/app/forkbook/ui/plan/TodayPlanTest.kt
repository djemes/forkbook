package app.forkbook.ui.plan

import app.forkbook.core.data.plan.PlanData
import app.forkbook.core.model.MealKind
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TodayPlanTest {
    private fun of(state: PlanUiState) = TodayPlan.of(state.day(state.today)!!, state.days, state.data.meals)

    @Test fun `today's recipe can be cooked, and a fixed meal isn't news`() {
        val today = of(PlanSamples.state())
        assertThat(today.meals.map { it.title }).containsExactly("Salmon with roasted broccoli")
        assertThat(today.toCook?.recipeId).isEqualTo("salmon")
    }

    @Test fun `leftovers need no cooking`() {
        val today = of(PlanSamples.state(now = PlanSamples.today.plusDays(1)))
        assertThat(today.meals.map { it.title }).containsExactly("Turkey and black bean chili")
        assertThat(today.toCook).isNull()
    }

    @Test fun `an empty dinner is only mentioned to someone planning this week`() {
        val data = PlanSamples.data
        assertThat(of(PlanSamples.state(data.copy(meals = data.meals.filter { it.date != PlanSamples.today }, cooks = data.cooks - data.cooks[1]))).open).isEqualTo(MealKind.DINNER)
        assertThat(of(PlanSamples.state(PlanData(fixed = data.fixed))).isEmpty).isTrue()
    }
}
