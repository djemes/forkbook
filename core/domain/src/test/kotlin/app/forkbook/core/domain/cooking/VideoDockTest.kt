package app.forkbook.core.domain.cooking

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class VideoDockTest {

    @Test fun aCardLetGoSettlesInTheNearestCorner() {
        assertThat(VideoDock.nearest(10f, 10f, 400f, 600f)).isEqualTo(DockCorner.TOP_START)
        assertThat(VideoDock.nearest(390f, 20f, 400f, 600f)).isEqualTo(DockCorner.TOP_END)
        assertThat(VideoDock.nearest(30f, 500f, 400f, 600f)).isEqualTo(DockCorner.BOTTOM_START)
        assertThat(VideoDock.nearest(300f, 400f, 400f, 600f)).isEqualTo(DockCorner.BOTTOM_END)
    }

    @Test fun rightToLeftSwapsStartAndEnd() {
        assertThat(VideoDock.nearest(10f, 10f, 400f, 600f, rtl = true)).isEqualTo(DockCorner.TOP_END)
        assertThat(VideoDock.position(DockCorner.TOP_END, 400f, 600f, 240f, 180f, 12f, rtl = true)).isEqualTo(12f to 12f)
    }

    @Test fun eachCornerIsAMarginInFromItsEdges() {
        assertThat(VideoDock.position(DockCorner.TOP_START, 400f, 600f, 240f, 180f, 12f)).isEqualTo(12f to 12f)
        assertThat(VideoDock.position(DockCorner.BOTTOM_END, 400f, 600f, 240f, 180f, 12f)).isEqualTo(148f to 408f)
        // A card larger than the area stays at the margin rather than leaving it.
        assertThat(VideoDock.position(DockCorner.BOTTOM_END, 200f, 100f, 240f, 180f, 12f)).isEqualTo(12f to 12f)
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
