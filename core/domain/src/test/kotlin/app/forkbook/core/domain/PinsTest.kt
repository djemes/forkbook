package app.forkbook.core.domain

import app.forkbook.core.model.Origin
import app.forkbook.core.model.RecipeSummary
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PinsTest {
    private fun recipe(id: String, pin: Long? = null) =
        RecipeSummary(id, id, null, Origin.MANUAL, null, false, false, null, 1.0, null, 0, null, pinOrder = pin)

    @Test fun pinnedComeFirstInTheirOwnOrderAndTheRestKeepTheSort() {
        val sorted = listOf(recipe("a"), recipe("b", pin = 5), recipe("c"), recipe("d", pin = -2), recipe("e"))
        val split = Pins.split(sorted, searching = false)
        assertThat(split.pinned.map { it.id }).containsExactly("d", "b").inOrder()
        assertThat(split.others.map { it.id }).containsExactly("a", "c", "e").inOrder()
    }

    @Test fun searchIgnoresPins() {
        val ranked = listOf(recipe("c"), recipe("b", pin = 1), recipe("a"))
        val split = Pins.split(ranked, searching = true)
        assertThat(split.pinned).isEmpty()
        assertThat(split.others.map { it.id }).containsExactly("c", "b", "a").inOrder()
    }

    @Test fun aPinnedRecipeTheFiltersHideStaysHidden() {
        // The filters have already narrowed the list: nothing brings a hidden pinned recipe back.
        val filtered = listOf(recipe("a"), recipe("c", pin = 0))
        assertThat(Pins.split(filtered, searching = false).pinned.map { it.id }).containsExactly("c")
    }

    @Test fun noPinsMeansNoPinnedPart() {
        val split = Pins.split(listOf(recipe("a"), recipe("b")), searching = false)
        assertThat(split.pinned).isEmpty()
        assertThat(split.others).hasSize(2)
    }

    @Test fun newPinsGoAboveTheTopOneInTheGivenOrder() {
        assertThat(Pins.atTop(currentMin = 0, ids = listOf("x", "y"))).containsExactly("x" to -2L, "y" to -1L).inOrder()
        assertThat(Pins.atTop(currentMin = null, ids = listOf("x"))).containsExactly("x" to -1L)
        assertThat(Pins.atTop(currentMin = 3, ids = listOf("x", "x"))).containsExactly("x" to 2L)
    }

    @Test fun mergedPinsGoBelowThisPhonesPins() {
        assertThat(Pins.atBottom(currentMax = 4, ids = listOf("x", "y"))).containsExactly("x" to 5L, "y" to 6L).inOrder()
        assertThat(Pins.atBottom(currentMax = null, ids = listOf("x"))).containsExactly("x" to 0L)
    }

    @Test fun reorderNumbersFromTheTop() {
        assertThat(Pins.inOrder(listOf("c", "a", "b"))).containsExactly("c" to 0L, "a" to 1L, "b" to 2L).inOrder()
    }

    @Test fun reorderingWhatsShownKeepsHiddenPinsInPlace() {
        // b and d are hidden by a filter; a, c and e were dragged into e, a, c.
        assertThat(Pins.spliced(listOf("a", "b", "c", "d", "e"), listOf("e", "a", "c"))).containsExactly("e", "b", "a", "d", "c").inOrder()
        // x was unpinned meanwhile.
        assertThat(Pins.spliced(listOf("a", "b"), listOf("x", "b", "a"))).containsExactly("b", "a").inOrder()
    }

    @Test fun movedShiftsOneRecipe() {
        val ids = listOf("a", "b", "c", "d")
        assertThat(Pins.moved(ids, 0, 2)).containsExactly("b", "c", "a", "d").inOrder()
        assertThat(Pins.moved(ids, 3, 0)).containsExactly("d", "a", "b", "c").inOrder()
        assertThat(Pins.moved(ids, 1, 1)).isEqualTo(ids)
        assertThat(Pins.moved(ids, 0, 4)).isEqualTo(ids)
    }
}
