package app.forkbook.core.domain.cooking

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class VideoDockTest {

    // A phone's step area in dp: 400 × 600, a 240 × 135 card, 12 dp margins.
    private fun nearest(x: Float, y: Float, rtl: Boolean = false) = VideoDock.nearest(x, y, 400f, 600f, 240f, 135f, 12f, rtl)

    @Test fun aCardLetGoSettlesInTheNearestOfSixPlaces() {
        assertThat(nearest(10f, 10f)).isEqualTo(DockSpot.TOP_START)
        assertThat(nearest(200f, 30f)).isEqualTo(DockSpot.TOP_CENTER)
        assertThat(nearest(390f, 20f)).isEqualTo(DockSpot.TOP_END)
        assertThat(nearest(30f, 500f)).isEqualTo(DockSpot.BOTTOM_START)
        assertThat(nearest(210f, 560f)).isEqualTo(DockSpot.BOTTOM_CENTER)
        assertThat(nearest(390f, 400f)).isEqualTo(DockSpot.BOTTOM_END)
    }

    @Test fun rightToLeftSwapsStartAndEnd() {
        assertThat(nearest(10f, 10f, rtl = true)).isEqualTo(DockSpot.TOP_END)
        assertThat(VideoDock.position(DockSpot.TOP_END, 400f, 600f, 240f, 180f, 12f, rtl = true)).isEqualTo(12f to 12f)
        assertThat(VideoDock.position(DockSpot.TOP_CENTER, 400f, 600f, 240f, 180f, 12f, rtl = true)).isEqualTo(80f to 12f)
    }

    @Test fun eachPlaceIsAMarginInFromItsEdges() {
        assertThat(VideoDock.position(DockSpot.TOP_START, 400f, 600f, 240f, 180f, 12f)).isEqualTo(12f to 12f)
        assertThat(VideoDock.position(DockSpot.BOTTOM_END, 400f, 600f, 240f, 180f, 12f)).isEqualTo(148f to 408f)
        assertThat(VideoDock.position(DockSpot.BOTTOM_CENTER, 400f, 600f, 240f, 180f, 12f)).isEqualTo(80f to 408f)
        // A card larger than the area stays at the margin rather than leaving it.
        assertThat(VideoDock.position(DockSpot.BOTTOM_END, 200f, 100f, 240f, 180f, 12f)).isEqualTo(12f to 12f)
    }

    @Test fun aCentreTooCloseToTheCornersIsLeftOut() {
        assertThat(VideoDock.spots(400f, 600f, 240f, 135f, 12f)).hasSize(6)
        // A window hardly wider than the card: the centre would be the corners again.
        val narrow = VideoDock.spots(300f, 600f, 240f, 135f, 12f)
        assertThat(narrow).containsExactly(DockSpot.TOP_START, DockSpot.TOP_END, DockSpot.BOTTOM_START, DockSpot.BOTTOM_END)
        assertThat(VideoDock.nearest(150f, 60f, 300f, 600f, 240f, 135f, 12f)).isAnyOf(DockSpot.TOP_START, DockSpot.TOP_END)
    }

    @Test fun theHintLeansTowardTheNextPlaceInItsRow() {
        val all = DockSpot.entries
        assertThat(VideoDock.neighbour(DockSpot.BOTTOM_END, all)).isEqualTo(DockSpot.BOTTOM_CENTER)
        assertThat(VideoDock.neighbour(DockSpot.TOP_CENTER, all)).isEqualTo(DockSpot.TOP_END)
        val corners = all.filter { it.column != DockColumn.CENTER }
        assertThat(VideoDock.neighbour(DockSpot.BOTTOM_END, corners)).isEqualTo(DockSpot.BOTTOM_START)
    }

    @Test fun theVideoIsSizedByTheWindowAndNeverUnderYouTubesMinimum() {
        assertThat(VideoDock.videoWidth(411f, 2.625f, 12f)).isEqualTo(VideoDock.PHONE_WIDTH)
        assertThat(VideoDock.videoWidth(800f, 2f, 12f)).isEqualTo(VideoDock.WIDE_WIDTH)
        // At 1 px per dp, 200 px high needs a video about 356 dp wide, but not wider than the window allows.
        val lowDensity = VideoDock.videoWidth(411f, 1f, 12f)
        assertThat(VideoDock.videoHeight(lowDensity)).isAtLeast(VideoDock.YOUTUBE_MIN_PX)
        assertThat(VideoDock.videoWidth(300f, 1f, 12f)).isEqualTo(276f)
        assertThat(VideoDock.videoHeight(240f)).isEqualTo(135f)
    }

    @Test fun theStepsLeaveRoomForTheCardAndItsMargins() {
        assertThat(VideoDock.reserved(183f, 12f)).isEqualTo(207f)
    }
}
