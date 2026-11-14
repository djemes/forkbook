package app.forkbook.core.domain.cooking

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Across the area: the start edge, the middle, the end edge. Start and end follow the layout direction. */
enum class DockColumn { START, CENTER, END }

/**
 * The six places cooking mode's video can rest (Phase 8.16; top and bottom centre added with the owner's feedback of
 * 2026-11-14). Start and end follow the layout direction.
 */
enum class DockSpot(val top: Boolean, val column: DockColumn) {
    TOP_START(top = true, column = DockColumn.START),
    TOP_CENTER(top = true, column = DockColumn.CENTER),
    TOP_END(top = true, column = DockColumn.END),
    BOTTOM_START(top = false, column = DockColumn.START),
    BOTTOM_CENTER(top = false, column = DockColumn.CENTER),
    BOTTOM_END(top = false, column = DockColumn.END),
}

/**
 * Where cooking mode's floating video sits and how big it is (Phase 8.16). Pure arithmetic in one unit (dp, or pixels
 * throughout), so it's tested without a screen. The card is the 16:9 video.
 */
object VideoDock {
    /** The card's width on phones, and on windows from [WIDE_WINDOW] wide. */
    const val PHONE_WIDTH = 240f
    const val WIDE_WIDTH = 320f
    const val WIDE_WINDOW = 600f

    /** YouTube's embedded player must be at least 200 × 200 pixels (its Required Minimum Functionality). */
    const val YOUTUBE_MIN_PX = 200f

    private const val VIDEO_RATIO = 16f / 9f

    /**
     * The places the card can rest in an [areaWidth] × [areaHeight] area. Each one lies in the strip the steps leave free
     * on its side ([reserved]), so none covers the step. A centre is left out when it would be within [MIN_APART] of the
     * card's width from a corner (an area hardly wider than the card), where it would be the same place twice.
     */
    @Suppress("LongParameterList") // An area, a card and a margin.
    fun spots(areaWidth: Float, areaHeight: Float, cardWidth: Float, cardHeight: Float, margin: Float, rtl: Boolean = false): List<DockSpot> {
        val start = position(DockSpot.TOP_START, areaWidth, areaHeight, cardWidth, cardHeight, margin, rtl).first
        val center = position(DockSpot.TOP_CENTER, areaWidth, areaHeight, cardWidth, cardHeight, margin, rtl).first
        val roomy = abs(center - start) >= cardWidth * MIN_APART
        return DockSpot.entries.filter { roomy || it.column != DockColumn.CENTER }
    }

    /**
     * Where a card whose centre is at ([x], [y]) settles, or would settle if let go now: the place among [spots] whose
     * centre is nearest.
     */
    @Suppress("LongParameterList") // A point, an area, a card and a margin.
    fun nearest(
        x: Float,
        y: Float,
        areaWidth: Float,
        areaHeight: Float,
        cardWidth: Float,
        cardHeight: Float,
        margin: Float,
        rtl: Boolean = false,
    ): DockSpot = spots(areaWidth, areaHeight, cardWidth, cardHeight, margin, rtl).minBy { spot ->
        val (left, top) = position(spot, areaWidth, areaHeight, cardWidth, cardHeight, margin, rtl)
        val dx = left + cardWidth / 2 - x
        val dy = top + cardHeight / 2 - y
        dx * dx + dy * dy
    }

    /** The card's top-left corner at [spot], [margin] in from the area's edges (a centre is halfway across). */
    @Suppress("LongParameterList") // An area, a card and a margin.
    fun position(spot: DockSpot, areaWidth: Float, areaHeight: Float, cardWidth: Float, cardHeight: Float, margin: Float, rtl: Boolean = false): Pair<Float, Float> {
        val left = margin
        val right = max(margin, areaWidth - cardWidth - margin)
        val x = when (spot.column) {
            DockColumn.CENTER -> max(margin, (areaWidth - cardWidth) / 2)
            DockColumn.START -> if (rtl) right else left
            DockColumn.END -> if (rtl) left else right
        }
        val y = if (spot.top) margin else max(margin, areaHeight - cardHeight - margin)
        return x to y
    }

    /**
     * The place next to [spot] in its row that a nudge leans towards (the one-time hint): the centre from a corner, the
     * end from the centre. Null when the row has only one place to go to.
     */
    fun neighbour(spot: DockSpot, spots: List<DockSpot>): DockSpot? {
        val row = spots.filter { it.top == spot.top && it != spot }
        val wanted = if (spot.column == DockColumn.CENTER) DockColumn.END else DockColumn.CENTER
        return row.firstOrNull { it.column == wanted } ?: row.firstOrNull()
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

    /** A centre this many card widths or less from a corner is too close to be a place of its own. */
    private const val MIN_APART = 0.25f
}
