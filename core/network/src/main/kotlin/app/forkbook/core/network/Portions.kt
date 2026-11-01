package app.forkbook.core.network

import app.forkbook.core.model.ServingSize

/**
 * USDA writes portions as "1 cup, chopped" or amount 0.5 + "cup"; Forkbook stores the weight of one unit
 * without the amount ("cup, chopped" = 160 g), like tools/fooddb/build_fooddb.py, so the bundled and online
 * foods weigh the same way.
 */
internal object Portions {
    private val LEADING = Regex("""^\s*(\d+(?:\.\d+)?(?:\s*/\s*\d+)?|\d+\s+\d+/\d+)\s+(.*)$""")

    fun perOne(amount: Double?, label: String, grams: Double): ServingSize? {
        val (textAmount, rest) = split(label)
        val total = (amount?.takeIf { it > 0 } ?: 1.0) * textAmount
        val clean = rest.trim()
        if (clean.isEmpty() || grams <= 0 || clean.equals("Quantity not specified", ignoreCase = true)) return null
        return ServingSize(clean, grams / total)
    }

    /** "1 cup" → 1.0, "cup"; "1/2 cup" → 0.5, "cup"; "cup" → 1.0, "cup". */
    fun split(text: String): Pair<Double, String> {
        val m = LEADING.find(text) ?: return 1.0 to text
        val a = m.groupValues[1].trim()
        val value = when {
            ' ' in a && '/' in a -> a.split(' ').let { (w, f) -> w.toDouble() + fraction(f) }
            '/' in a -> fraction(a)
            else -> a.toDouble()
        }
        return (value.takeIf { it > 0 } ?: 1.0) to m.groupValues[2]
    }

    private fun fraction(f: String): Double {
        val (n, d) = f.replace(" ", "").split('/')
        return if (d.toDouble() == 0.0) 1.0 else n.toDouble() / d.toDouble()
    }
}
