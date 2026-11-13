package app.forkbook.core.domain.cooking

import kotlin.math.max
import kotlin.math.min

/** The four places cooking mode's video can rest (Phase 8.16). Start and end follow the layout direction. */
enum class DockCorner(val top: Boolean, val start: Boolean) {
    TOP_START(top = true, start = true),
    TOP_END(top = true, start = false),
    BOTTOM_START(top = false, start = true),
    BOTTOM_END(top = false, start = false),
}

/**
 * Where cooking mode's floating video sits and how big it is (Phase 8.16). Pure arithmetic in one unit (dp, or pixels
 * throughout), so it's tested without a screen. The card is the 16:9 video with a row of buttons above it.
 */
object VideoDock {
    /** The card's width on phones, and on windows from [WIDE_WINDOW] wide. */
    const val PHONE_WIDTH = 240f
    const val WIDE_WIDTH = 320f
    const val WIDE_WINDOW = 600f

    /** YouTube's embedded player must be at least 200 × 200 pixels (its Required Minimum Functionality). */
    const val YOUTUBE_MIN_PX = 200f

    private const val VIDEO_RATIO = 16f / 9f

    /** Where a card let go with its centre at ([x], [y]) in an [areaWidth] × [areaHeight] area settles. */
    fun nearest(x: Float, y: Float, areaWidth: Float, areaHeight: Float, rtl: Boolean = false): DockCorner {
        val left = x < areaWidth / 2
        val top = y < areaHeight / 2
        val start = left != rtl
        return when {
            top && start -> DockCorner.TOP_START
            top -> DockCorner.TOP_END
            start -> DockCorner.BOTTOM_START
            else -> DockCorner.BOTTOM_END
        }
    }

    /** The card's top-left corner at [corner], [margin] in from the area's edges. */
    @Suppress("LongParameterList") // An area, a card and a margin.
    fun position(corner: DockCorner, areaWidth: Float, areaHeight: Float, cardWidth: Float, cardHeight: Float, margin: Float, rtl: Boolean = false): Pair<Float, Float> {
        val onLeft = corner.start != rtl
        val x = if (onLeft) margin else max(margin, areaWidth - cardWidth - margin)
        val y = if (corner.top) margin else max(margin, areaHeight - cardHeight - margin)
        return x to y
    }

    /**
     * The video's width in dp for a window [windowWidth] dp wide at [density] pixels per dp: [PHONE_WIDTH], or
     * [WIDE_WIDTH] on wide windows, never so small that the video is under YouTube's minimum height, and never wider than
     * the window less [margin] on each side.
     */
    fun videoWidth(windowWidth: Float, density: Float, margin: Float): Float {
        val wanted = if (windowWidth >= WIDE_WINDOW) WIDE_WIDTH else PHONE_WIDTH
        val minimum = YOUTUBE_MIN_PX / density * VIDEO_RATIO
        return min(max(wanted, minimum), windowWidth - 2 * margin)
    }

    fun videoHeight(width: Float): Float = width / VIDEO_RATIO

    /** The room the steps leave free on the card's side: the card's height and a [margin] each side of it. */
    fun reserved(cardHeight: Float, margin: Float): Float = cardHeight + 2 * margin
}
