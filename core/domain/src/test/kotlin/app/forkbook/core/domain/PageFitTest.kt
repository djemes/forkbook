package app.forkbook.core.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PageFitTest {
    /** Content whose height grows with the scale, on a page [page] high. */
    private fun fits(height: Float, page: Float) = { scale: Float -> height * scale <= page }

    @Test fun aShortRecipeKeepsFullSize() {
        assertThat(PageFit.largestScale(0.5f, 1f, fits(600f, 700f))).isEqualTo(1f)
    }

    @Test fun aLongRecipeShrinksJustEnough() {
        val scale = PageFit.largestScale(0.5f, 1f, fits(1000f, 700f))
        assertThat(1000f * scale).isAtMost(700f)
        assertThat(scale).isWithin(0.001f).of(0.7f)
    }

    @Test fun onePastTheSmallestSizeStopsThere() {
        assertThat(PageFit.largestScale(0.5f, 1f, fits(3000f, 700f))).isEqualTo(0.5f)
    }
}
