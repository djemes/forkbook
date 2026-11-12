package app.forkbook.core.domain.ingredient

/**
 * Reads the amount at the start of an ingredient line: "2", "1.5", "1,5", "½", "1½", "1 1/2", "1-1/2",
 * ranges ("2-3", "2 to 3", "2 a 3", "1/2–3/4"), and number words in English and Portuguese ("a", "one", "half a",
 * "a dozen", "uma", "meia"), in [NUMBER_WORDS] (planning/ARCHITECTURE.md §4).
 */
internal object Amounts {

    /** A parsed amount and how many characters of the input it used. */
    data class Read(val low: Double, val high: Double?, val length: Int)

    private val VULGAR = mapOf(
        '½' to 0.5, '⅓' to 1.0 / 3, '⅔' to 2.0 / 3, '¼' to 0.25, '¾' to 0.75, '⅕' to 0.2, '⅖' to 0.4, '⅗' to 0.6,
        '⅘' to 0.8, '⅙' to 1.0 / 6, '⅚' to 5.0 / 6, '⅛' to 0.125, '⅜' to 0.375, '⅝' to 0.625, '⅞' to 0.875,
    )
    private val VULGAR_CLASS = VULGAR.keys.joinToString("")

    // One amount: mixed numbers first, so "1 1/2" and "1-1/2" aren't read as "1" or as a range.
    private const val DECIMAL = """\d+(?:[.,]\d+)?"""
    private const val FRACTION = """\d+\s*/\s*\d+"""
    val SINGLE = """(?:\d+\s+\d+\s*/\s*\d+|\d+-\d+/\d+|\d+\s*[$VULGAR_CLASS]|[$VULGAR_CLASS]|$FRACTION|$DECIMAL)"""
    private val RANGE = Regex("""^($SINGLE)(?:\s*(?:-|–|—|to|or|a|ou)\s*($SINGLE))?""")

    val NUMBER_WORDS = mapOf(
        "a" to 1.0, "an" to 1.0, "one" to 1.0, "two" to 2.0, "three" to 3.0, "four" to 4.0, "five" to 5.0,
        "six" to 6.0, "seven" to 7.0, "eight" to 8.0, "nine" to 9.0, "ten" to 10.0, "eleven" to 11.0, "twelve" to 12.0,
        "half" to 0.5, "a half" to 0.5, "half a" to 0.5, "half an" to 0.5, "one half" to 0.5, "a quarter" to 0.25,
        "a dozen" to 12.0, "one dozen" to 12.0, "dozen" to 12.0, "a couple of" to 2.0, "a couple" to 2.0,
        "a few" to 3.0, "few" to 3.0,
        // Portuguese.
        "um" to 1.0, "uma" to 1.0, "dois" to 2.0, "duas" to 2.0, "três" to 3.0, "tres" to 3.0, "quatro" to 4.0,
        "cinco" to 5.0, "seis" to 6.0, "sete" to 7.0, "oito" to 8.0, "nove" to 9.0, "dez" to 10.0,
        "meio" to 0.5, "meia" to 0.5, "metade de" to 0.5, "uma dúzia" to 12.0, "uma duzia" to 12.0, "meia dúzia" to 6.0, "meia duzia" to 6.0,
    )

    // Longest phrases first, whole words only.
    private val WORDS = Regex(
        "^(" + NUMBER_WORDS.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) } + """)(?![\p{L}])""",
        RegexOption.IGNORE_CASE,
    )

    /** The amount at the start of [text], or null. A number followed by "%" ("2% milk") isn't an amount. */
    fun read(text: String): Read? = readDigits(text) ?: readWords(text)

    private fun readDigits(text: String): Read? {
        val m = RANGE.find(text) ?: return null
        val after = text.substring(m.range.last + 1).trimStart()
        if (after.startsWith("%")) return null
        val low = value(m.groupValues[1]) ?: return null
        val high = m.groupValues[2].takeIf { it.isNotEmpty() }?.let(::value)
        // "2 or 3" is a range; "1-2" too. A high end below the low end is a typo or a date: ignore it.
        val validHigh = high?.takeIf { it > low }
        val length = if (high != null && validHigh == null) m.groups[1]!!.range.last + 1 else m.range.last + 1
        return Read(low, validHigh, length)
    }

    private fun readWords(text: String): Read? {
        val m = WORDS.find(text) ?: return null
        var value = NUMBER_WORDS.getValue(m.value.lowercase())
        var length = m.value.length
        // "a dozen", "two dozen"
        val rest = text.substring(length)
        val dozen = DOZEN.find(rest)
        if (dozen != null && value != 12.0) {
            value *= 12
            length += dozen.value.length
        }
        return Read(value, null, length)
    }

    private val DOZEN = Regex("""^\s+(?:dozen|dúzias?|duzias?)(?![\p{L}])""", RegexOption.IGNORE_CASE)
    private val DECIMAL_COMMA = Regex("""^(\d+),(\d+)$""")
    private val MIXED_SPACE = Regex("""^(\d+)\s+(\d+)\s*/\s*(\d+)$""")
    private val MIXED_DASH = Regex("""^(\d+)-(\d+)/(\d+)$""")
    private val WHOLE_VULGAR = Regex("""^(\d+)\s*([$VULGAR_CLASS])$""")
    private val SIMPLE_FRACTION = Regex("""^(\d+)\s*/\s*(\d+)$""")

    /** Value of one amount token, or null if it isn't one. */
    fun value(token: String): Double? {
        val t = token.trim()
        val mixed = MIXED_SPACE.find(t) ?: MIXED_DASH.find(t)
        val wholeVulgar = WHOLE_VULGAR.find(t)
        val fraction = SIMPLE_FRACTION.find(t)
        return when {
            mixed != null -> mixed(mixed)
            wholeVulgar != null -> wholeVulgar.groupValues[1].toDouble() + VULGAR.getValue(wholeVulgar.groupValues[2][0])
            t.length == 1 && t[0] in VULGAR -> VULGAR.getValue(t[0])
            fraction != null -> fraction.groupValues[2].toDouble().takeIf { it != 0.0 }?.let { fraction.groupValues[1].toDouble() / it }
            else -> decimal(t)
        }
    }

    private fun mixed(m: MatchResult): Double? {
        val d = m.groupValues[3].toDouble()
        if (d == 0.0) return null
        return m.groupValues[1].toDouble() + m.groupValues[2].toDouble() / d
    }

    /** "1.5" and "1,5" are 1.5; "1,000" is a thousand (three digits after the comma). */
    private fun decimal(t: String): Double? {
        val comma = DECIMAL_COMMA.find(t)
        if (comma != null) {
            val decimals = comma.groupValues[2]
            return if (decimals.length == 3) (comma.groupValues[1] + decimals).toDouble() else "${comma.groupValues[1]}.$decimals".toDouble()
        }
        return t.toDoubleOrNull()
    }
}
