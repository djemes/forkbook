package app.forkbook.core.domain.ingredient

import app.forkbook.core.model.Dimension
import app.forkbook.core.model.MeasureUnit

/** An amount of a mass or volume unit. */
internal data class Measure(val value: Double, val unit: MeasureUnit) {
    val base: Double get() = value * unit.factor
}

/** What the start of a line says: amount, unit, size, and the rest of the text. */
internal data class Lead(
    val quantity: Double?,
    val quantityMax: Double?,
    val unit: MeasureUnit?,
    val unitRaw: String?,
    val size: String?,
    /** A mass or volume between the amount and a container: "2 x 400 g cans", "1 15-oz can". */
    val packageMeasure: Measure?,
    val rest: String,
)

/** Reads the amount and unit at the start of an ingredient line, with sizes, "x" counts, "plus" and "/" forms. */
internal object LeadReader {

    private val MULTIPLIER = Regex("""^(\d+)\s*[x×]\s*(?=\d)""", RegexOption.IGNORE_CASE)
    private val COMBINED = Regex("""^(?:plus|\+|and)\s+""", RegexOption.IGNORE_CASE)
    private val SLASH_ALT = Regex("""^/\s*""")
    private val OF = Regex("""^(?:of|de|do|da|dos|das)(?![\p{L}])\s*""", RegexOption.IGNORE_CASE)
    private val DOZEN = Regex("""^(?:dozen|dúzias?|duzias?)(?![\p{L}])\s*""", RegexOption.IGNORE_CASE)
    val UNCOUNTED_UNITS = setOf(MeasureUnit.PINCH, MeasureUnit.DASH, MeasureUnit.DROP)

    private class State(var rest: String) {
        var low = 0.0
        var high: Double? = null
        var unit: UnitWords.Read? = null
        var size: String? = null
        var packageMeasure: Measure? = null

        fun eat(regex: Regex): MatchResult? = regex.find(rest)?.also { rest = rest.substring(it.range.last + 1) }

        fun skip(length: Int) {
            rest = rest.substring(length).trimStart()
        }
    }

    fun read(text: String): Lead {
        val s = State(text)
        val multiplier = s.eat(MULTIPLIER)?.groupValues?.get(1)?.toDouble()
        val amount = Amounts.read(s.rest) ?: return withoutAmount(s.rest.trimStart())
        s.skip(amount.length)
        val dozens = if (s.eat(DOZEN) != null) 12.0 else 1.0
        s.low = amount.low * dozens
        s.high = amount.high?.times(dozens)
        s.rest = LineText.skipWords(s.rest, LineText.MODIFIERS)
        readSize(s)
        readUnit(s, multiplier)
        if (multiplier != null) applyMultiplier(s, multiplier)
        s.unit?.let { s.skip(it.length) }
        // Portuguese says how full after the spoon: "2 colheres de sopa cheias de açúcar".
        if (s.unit != null) s.rest = LineText.skipWords(s.rest, LineText.MODIFIERS_AFTER)
        readCombined(s)
        if (s.eat(SLASH_ALT) != null) s.rest = readMeasure(s.rest)?.second ?: s.rest
        if (s.size == null) readSize(s)
        s.eat(OF)
        return Lead(s.low, s.high, s.unit?.unit, s.unit?.raw?.trim(), s.size, s.packageMeasure, s.rest.trim())
    }

    /** No number: "pinch of nutmeg" is still a pinch; "large eggs" still has a size. */
    private fun withoutAmount(text: String): Lead {
        UnitWords.read(text)?.takeIf { it.unit in UNCOUNTED_UNITS }?.let { u ->
            val s = State(text.substring(u.length).trimStart())
            s.eat(OF)
            return Lead(null, null, u.unit, u.raw.trim(), null, null, s.rest.trim())
        }
        val (size, afterSize) = LineText.readWord(text, LineText.SIZES)
        return Lead(null, null, null, null, size, null, afterSize ?: text)
    }

    private fun readSize(s: State) {
        val (size, after) = LineText.readWord(s.rest, LineText.SIZES)
        if (size != null && after != null) {
            s.size = size
            s.rest = after
        }
    }

    /** The unit word, or a package size before a container: "1 15-oz can", "2 x 400 g tins". */
    private fun readUnit(s: State, multiplier: Double?) {
        s.unit = UnitWords.read(s.rest)
        if (s.unit != null && multiplier == null) return
        val (measure, after) = readMeasure(s.rest) ?: return
        val container = UnitWords.read(after)
        val isContainer = container != null && !UnitWords.isMeasure(container.unit)
        if (isContainer || multiplier != null) {
            s.packageMeasure = measure
            s.rest = after
            s.unit = container
        }
    }

    /** "2 x 400 g": the multiplier is the count, the amount is each package's size. */
    private fun applyMultiplier(s: State, multiplier: Double) {
        val u = s.unit
        if (s.packageMeasure == null && u != null && UnitWords.isMeasure(u.unit)) {
            s.packageMeasure = Measure(s.low, u.unit)
            s.skip(u.length)
            s.unit = UnitWords.read(s.rest)?.takeIf { !UnitWords.isMeasure(it.unit) }
        }
        s.low = multiplier
        s.high = null
    }

    /** "1 cup plus 2 tablespoons", "2 tbsp + 1 tsp", "1 lb 2 oz": added in the first unit's terms. */
    private fun readCombined(s: State) {
        val first = s.unit?.unit ?: return
        if (first.dimension == Dimension.COUNT) return
        val prefix = COMBINED.find(s.rest)
        val body = prefix?.let { s.rest.substring(it.range.last + 1) } ?: s.rest
        val (measure, after) = readMeasure(body) ?: return
        // Without "plus", only a mass after a mass is a second amount.
        if (measure.unit.dimension != first.dimension || prefix == null && !first.isMass) return
        val extra = measure.base / first.factor
        s.low += extra
        s.high = s.high?.plus(extra)
        s.rest = after
    }

    /** "15-oz", "400 g", "14.5 ounce", "3-4 lb" (the middle) at the start of [text]. */
    fun readMeasure(text: String): Pair<Measure, String>? {
        val amount = Amounts.read(text) ?: return null
        val after = text.substring(amount.length).trimStart().removePrefix("-").trimStart()
        val unit = UnitWords.read(after)?.takeIf { UnitWords.isMeasure(it.unit) } ?: return null
        val value = amount.high?.let { (amount.low + it) / 2 } ?: amount.low
        return Measure(value, unit.unit) to after.substring(unit.length).trimStart()
    }
}
