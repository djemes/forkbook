package app.forkbook.core.domain.units

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToLong

/**
 * The servings slider's scale (Phase 4.6), adapted from Forkcast's `PortionScale`: the recipe's own servings are fixed in
 * the middle of the track, fewer to the left and more to the right, each half evenly spaced on its own. The stops are
 * whole servings (owner, 2026-11-01), worked out from [written]:
 * - fewer: 1 and 2 (cooking for one or two), half and three quarters of the recipe, rounded down;
 * - more: 1½×, 2× and 3× the recipe, rounded, and 4× when that leaves fewer than three.
 *
 * A recipe for 4 gives 1 2 3 | 4 | 6 8 12; a recipe for 6 gives 1 2 3 4 | 6 | 9 12 18. Any other number is a custom
 * value between the stops, typed through Custom….
 */
class ServingScale(val written: Double) {

    val snaps: List<Double>

    /** Index of [written] in [snaps]. */
    val one: Int

    init {
        val below = listOf(1.0, 2.0, floor(written / 2), floor(written * 3 / 4))
            .filter { it >= 1.0 && it < written - TOLERANCE }
        val above = listOf(written * 1.5, written * 2, written * 3).map(::whole).toMutableList()
        if (above.filter { it > written + TOLERANCE }.distinct().size < MIN_ABOVE) above += whole(written * 4)
        val more = above.filter { it > written + TOLERANCE && it <= MAX }
        snaps = (below.distinct().sorted() + written + more.distinct().sorted())
        one = below.distinct().size
    }

    /** Where stop [index] sits on the track, from 0 (left end) to 1 (right end). */
    fun position(index: Int): Double {
        require(index in snaps.indices)
        val left = one
        val right = snaps.lastIndex - one
        return when {
            snaps.size == 1 -> HALF
            left == 0 -> index.toDouble() / right
            right == 0 -> index.toDouble() / left
            index <= one -> HALF * index / left
            else -> HALF + HALF * (index - one) / right
        }
    }

    /** The stop nearest to a point on the track (a drag or a tap), [fraction] from 0 to 1. */
    fun nearestIndex(fraction: Double): Int = snaps.indices.minBy { abs(position(it) - fraction.coerceIn(0.0, 1.0)) }

    /** The stop [servings] is, or null for a custom number between or beyond them. */
    fun indexOf(servings: Double): Int? = snaps.indexOfFirst { abs(it - servings) < TOLERANCE }.takeIf { it >= 0 }

    /** Where the thumb shows for any number: on its stop, between its neighbours, or at an end. */
    fun positionOf(servings: Double): Double {
        indexOf(servings)?.let { return position(it) }
        if (servings <= snaps.first()) return 0.0
        if (servings >= snaps.last()) return 1.0
        val upper = snaps.indexOfFirst { it > servings }
        val lower = upper - 1
        val t = (servings - snaps[lower]) / (snaps[upper] - snaps[lower])
        return position(lower) + t * (position(upper) - position(lower))
    }

    /** One stop left or right (TalkBack's adjust gestures): from a custom number, the next stop that way. */
    fun step(servings: Double, up: Boolean): Double {
        indexOf(servings)?.let { i -> return snaps[(if (up) i + 1 else i - 1).coerceIn(snaps.indices)] }
        return if (up) snaps.firstOrNull { it > servings } ?: snaps.last() else snaps.lastOrNull { it < servings } ?: snaps.first()
    }

    companion object {
        /** Typed servings: from ½ to 500, the range cooking mode always had. */
        const val MIN: Double = 0.5
        const val MAX: Double = 500.0

        private const val TOLERANCE = 0.005
        private const val HALF = 0.5
        private const val MIN_ABOVE = 3

        /** A typed number, kept in range and to two decimals. */
        fun custom(servings: Double): Double = (servings.coerceIn(MIN, MAX) * 100).roundToLong() / 100.0

        private fun whole(value: Double): Double = floor(value + HALF)
    }
}
