package app.forkbook.core.domain

/**
 * One recipe on one page (IMP-15, owner, 2026-11-03): the largest scale of the page's type and spacing at which
 * everything fits, searched between [min] and [max]. [fits] must be true for small scales once it's true for a large
 * one. When nothing fits even at [min], [min] is returned and the page is cut there.
 */
object PageFit {
    private const val STEPS = 12

    fun largestScale(min: Float, max: Float, fits: (Float) -> Boolean): Float {
        if (fits(max)) return max
        if (!fits(min)) return min
        var low = min
        var high = max
        repeat(STEPS) {
            val mid = (low + high) / 2
            if (fits(mid)) low = mid else high = mid
        }
        return low
    }
}
