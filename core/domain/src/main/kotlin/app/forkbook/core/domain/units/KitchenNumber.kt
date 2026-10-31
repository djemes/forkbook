package app.forkbook.core.domain.units

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * A rounded amount as a cook reads it: a whole part and a kitchen fraction (¼, ⅓, ½, ⅔, ¾, ⅛…), or a
 * decimal for metric. The app turns it into text with locale-aware digits.
 */
data class KitchenNumber(val value: Double, val whole: Int, val numerator: Int, val denominator: Int) {
    val isFraction: Boolean get() = numerator != 0

    companion object {
        fun decimal(value: Double) = KitchenNumber(value, floor(value).toInt(), 0, 1)

        /** The nearest of [denominators]' fractions, e.g. 0.3 → ⅓ with 3 in the set, ¼ without. */
        fun fraction(value: Double, denominators: List<Int>): KitchenNumber {
            val whole = floor(value).toInt()
            val part = value - whole
            var best = KitchenNumber(whole.toDouble(), whole, 0, 1)
            var bestError = part
            for (d in denominators) {
                val n = (part * d).roundToInt()
                val error = abs(part - n.toDouble() / d)
                if (error < bestError - 1e-9) {
                    bestError = error
                    best = when (n) {
                        0 -> KitchenNumber(whole.toDouble(), whole, 0, 1)
                        d -> KitchenNumber((whole + 1).toDouble(), whole + 1, 0, 1)
                        else -> reduced(whole, n, d)
                    }
                }
            }
            return best
        }

        private fun reduced(whole: Int, n: Int, d: Int): KitchenNumber {
            val g = gcd(n, d)
            return KitchenNumber(whole + n.toDouble() / d, whole, n / g, d / g)
        }

        private tailrec fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
    }
}
