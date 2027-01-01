package app.forkbook.core.domain.plan

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ServingStepsTest {
    @Test fun `cooking for one meal follows that meal`() {
        val more = ServingSteps(cooked = 1.0, mine = 1.0).mineMore()
        assertThat(more.mine).isEqualTo(1.25)
        assertThat(more.cooked).isEqualTo(1.25)
        assertThat(more.mineLess().cooked).isEqualTo(1.0)
    }

    @Test fun `a larger serving comes out of the leftovers`() {
        val steps = ServingSteps(cooked = 4.0, mine = 1.0, taken = 2.0).mineMore()
        assertThat(steps.cooked).isEqualTo(4.0)
        assertThat(steps.left).isEqualTo(0.75)
    }

    @Test fun `with nothing left over, a larger serving cooks more`() {
        assertThat(ServingSteps(cooked = 3.0, mine = 1.0, taken = 2.0).mineMore().cooked).isEqualTo(3.25)
    }

    @Test fun `what's cooked moves in whole servings and covers what's planned`() {
        assertThat(ServingSteps(cooked = 3.25, mine = 1.0).cookedMore().cooked).isEqualTo(4.0)
        assertThat(ServingSteps(cooked = 3.25, mine = 1.0).cookedLess().cooked).isEqualTo(3.0)
        assertThat(ServingSteps(cooked = 3.0, mine = 1.0, taken = 2.0).canCookedLess).isFalse()
        assertThat(ServingSteps(cooked = 1.0, mine = 0.5).canCookedLess).isFalse()
    }

    @Test fun `leftovers can't be more than there are`() {
        val steps = ServingSteps(cooked = 4.0, mine = 1.0, taken = 2.75, canCookMore = false)
        assertThat(steps.canMineMore).isTrue()
        assertThat(steps.mineMore().canMineMore).isFalse()
        assertThat(steps.canCookedMore).isFalse()
        assertThat(ServingSteps(cooked = 1.0, mine = 0.25).canMineLess).isFalse()
    }
}
