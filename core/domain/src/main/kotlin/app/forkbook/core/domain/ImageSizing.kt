package app.forkbook.core.domain

import kotlin.math.max
import kotlin.math.roundToInt

object ImageSizing {
    /** Longest edge of a stored cover image (LIB-6: size-capped). */
    const val MAX_COVER_EDGE = 2048

    /** [width] × [height] scaled down so the longer edge is at most [maxEdge]. Never scales up. */
    fun fit(width: Int, height: Int, maxEdge: Int = MAX_COVER_EDGE): Pair<Int, Int> {
        require(width > 0 && height > 0 && maxEdge > 0)
        val longest = max(width, height)
        if (longest <= maxEdge) return width to height
        val scale = maxEdge.toDouble() / longest
        return max(1, (width * scale).roundToInt()) to max(1, (height * scale).roundToInt())
    }
}
