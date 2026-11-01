package app.forkbook.core.domain.units

import kotlin.math.roundToInt

/**
 * Finds oven and liquid temperatures in step text ("350°F", "180 °C", "400 degrees F") and converts them
 * (CK-8). The app rebuilds the text with its own formatting; this only says where and to what.
 */
object TemperatureConverter {

    enum class Scale { CELSIUS, FAHRENHEIT }

    data class Span(
        val range: IntRange,
        val value: Double,
        val scale: Scale,
        /** The text already gives the other scale right next to it ("350°F (175°C)"): leave both alone. */
        val hasCounterpart: Boolean,
    )

    private val PATTERN = Regex(
        """(?<![\d.])(\d{2,3}(?:[.,]\d)?)\s*(?:°|º|˚|degrees?\s*|deg\.?\s*)?\s*([FC])(?![\p{L}])""",
        RegexOption.IGNORE_CASE,
    )
    private val DEGREE_REQUIRED = Regex("""°|º|˚|degree|deg""", RegexOption.IGNORE_CASE)

    fun find(text: String): List<Span> {
        val raw = PATTERN.findAll(text).mapNotNull { m ->
            val token = m.value
            val letter = m.groupValues[2]
            // "350 F" and "180C" count; a bare lowercase "c" ("2 c sugar") needs a degree sign.
            if (letter == "c" && !DEGREE_REQUIRED.containsMatchIn(token)) return@mapNotNull null
            val value = m.groupValues[1].replace(',', '.').toDouble()
            val scale = if (letter.equals("F", ignoreCase = true)) Scale.FAHRENHEIT else Scale.CELSIUS
            Triple(m.range, value, scale)
        }.toList()
        return raw.mapIndexed { i, (range, value, scale) ->
            val neighbours = listOfNotNull(raw.getOrNull(i - 1), raw.getOrNull(i + 1))
            val paired = neighbours.any { (r, _, s) ->
                s != scale && gap(text, range, r).length <= 4 && gap(text, range, r).all { it in " ()/[]|,;" }
            }
            Span(range, value, scale, paired)
        }
    }

    private fun gap(text: String, a: IntRange, b: IntRange): String =
        if (a.last < b.first) text.substring(a.last + 1, b.first) else text.substring(b.last + 1, a.first)

    /**
     * [span] in [target], rounded the way ovens and recipes set them: oven heats to 10 °C or 25 °F
     * (350 °F → 180 °C, 200 °C → 400 °F), lower temperatures to 5. Null when it's already in [target].
     */
    fun convert(span: Span, target: Scale): Double? {
        if (span.scale == target || span.hasCounterpart) return null
        return when (target) {
            Scale.CELSIUS -> {
                val c = (span.value - 32) * 5 / 9
                if (c >= 100) roundTo(c, 10) else roundTo(c, 5)
            }
            Scale.FAHRENHEIT -> {
                val f = span.value * 9 / 5 + 32
                if (f >= 200) roundTo(f, 25) else roundTo(f, 5)
            }
        }
    }

    private fun roundTo(v: Double, step: Int): Double = ((v / step).roundToInt() * step).toDouble()
}
