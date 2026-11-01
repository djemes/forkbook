package app.forkbook.core.domain.units

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ServingScaleTest {

    @Test fun `stops are whole servings around the recipe's own number`() {
        assertThat(ServingScale(4.0).snaps).containsExactly(1.0, 2.0, 3.0, 4.0, 6.0, 8.0, 12.0).inOrder()
        assertThat(ServingScale(6.0).snaps).containsExactly(1.0, 2.0, 3.0, 4.0, 6.0, 9.0, 12.0, 18.0).inOrder()
        assertThat(ServingScale(8.0).snaps).containsExactly(1.0, 2.0, 4.0, 6.0, 8.0, 12.0, 16.0, 24.0).inOrder()
        assertThat(ServingScale(2.0).snaps).containsExactly(1.0, 2.0, 3.0, 4.0, 6.0).inOrder()
        assertThat(ServingScale(24.0).snaps).containsExactly(1.0, 2.0, 12.0, 18.0, 24.0, 36.0, 48.0, 72.0).inOrder()
    }

    @Test fun `a recipe for one has nothing below and gains 4x`() {
        val scale = ServingScale(1.0)
        assertThat(scale.snaps).containsExactly(1.0, 2.0, 3.0, 4.0).inOrder()
        assertThat(scale.one).isEqualTo(0)
        assertThat(scale.position(0)).isEqualTo(0.0)
        assertThat(scale.position(3)).isEqualTo(1.0)
    }

    @Test fun `a written number that isn't whole stays in the middle`() {
        val scale = ServingScale(2.5)
        assertThat(scale.snaps).containsExactly(1.0, 2.0, 2.5, 4.0, 5.0, 8.0).inOrder()
        assertThat(scale.position(scale.one)).isEqualTo(0.5)
    }

    @Test fun `the recipe's number sits in the middle, each half evenly spaced`() {
        val scale = ServingScale(4.0)
        assertThat(scale.one).isEqualTo(3)
        assertThat(scale.position(scale.one)).isEqualTo(0.5)
        assertThat(scale.position(0)).isEqualTo(0.0)
        assertThat(scale.position(1)).isWithin(1e-9).of(1.0 / 6)
        assertThat(scale.position(4)).isWithin(1e-9).of(0.5 + 0.5 / 3)
        assertThat(scale.position(scale.snaps.lastIndex)).isEqualTo(1.0)
    }

    @Test fun `a drag snaps to the nearest stop`() {
        val scale = ServingScale(4.0)
        assertThat(scale.snaps[scale.nearestIndex(-0.2)]).isEqualTo(1.0)
        assertThat(scale.snaps[scale.nearestIndex(0.49)]).isEqualTo(4.0)
        assertThat(scale.snaps[scale.nearestIndex(0.7)]).isEqualTo(6.0)
        assertThat(scale.snaps[scale.nearestIndex(1.4)]).isEqualTo(12.0)
    }

    @Test fun `custom numbers sit between their neighbours or at an end`() {
        val scale = ServingScale(4.0)
        assertThat(scale.indexOf(5.0)).isNull()
        assertThat(scale.indexOf(3.999)).isEqualTo(3)
        // 5 is halfway between 4 and 6.
        assertThat(scale.positionOf(5.0)).isWithin(1e-9).of((scale.position(3) + scale.position(4)) / 2)
        assertThat(scale.positionOf(0.5)).isEqualTo(0.0)
        assertThat(scale.positionOf(40.0)).isEqualTo(1.0)
    }

    @Test fun `steps move one stop, from a custom number to the next one that way`() {
        val scale = ServingScale(4.0)
        assertThat(scale.step(4.0, up = true)).isEqualTo(6.0)
        assertThat(scale.step(4.0, up = false)).isEqualTo(3.0)
        assertThat(scale.step(12.0, up = true)).isEqualTo(12.0)
        assertThat(scale.step(5.0, up = true)).isEqualTo(6.0)
        assertThat(scale.step(5.0, up = false)).isEqualTo(4.0)
    }

    @Test fun `typed numbers stay in range, to two decimals`() {
        assertThat(ServingScale.custom(0.1)).isEqualTo(ServingScale.MIN)
        assertThat(ServingScale.custom(9_999.0)).isEqualTo(ServingScale.MAX)
        assertThat(ServingScale.custom(2.345)).isEqualTo(2.35)
    }

    @Test fun `huge recipes don't go past the maximum`() {
        assertThat(ServingScale(400.0).snaps.last()).isAtMost(ServingScale.MAX)
    }
}
