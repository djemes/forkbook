package app.forkbook.core.domain.timer

import app.forkbook.core.domain.ingredient.Amounts

/** A duration found in step text. A range keeps both ends; tapping starts [lowMs] (CK-4). */
data class TimerSpan(
    val range: IntRange,
    val lowMs: Long,
    val highMs: Long?,
    /** What the step does for this long ("Bake"), when the text says. */
    val name: String?,
)

/**
 * Finds durations in step text (CK-4), in English and Portuguese: "25 minutes", "1 hr 15 min", "25–30 minutes",
 * "1½ hours", "half an hour", "1h30", "meia hora", "uma hora e meia". Vague times ("overnight", "until golden",
 * "a few minutes") and repeats ("every 5 minutes") aren't timers. Derived at runtime, never stored.
 */
object TimerParser {

    private const val SECOND = 1_000L
    private const val MINUTE = 60 * SECOND
    private const val HOUR = 60 * MINUTE

    private enum class Unit(val ms: Long) { HOUR_UNIT(HOUR), MINUTE_UNIT(MINUTE), SECOND_UNIT(SECOND) }

    private val NUMBER_WORDS = mapOf(
        "a" to 1.0, "an" to 1.0, "one" to 1.0, "two" to 2.0, "three" to 3.0, "four" to 4.0, "five" to 5.0, "six" to 6.0,
        "seven" to 7.0, "eight" to 8.0, "nine" to 9.0, "ten" to 10.0, "twelve" to 12.0, "fifteen" to 15.0, "twenty" to 20.0,
        "thirty" to 30.0, "forty" to 40.0, "forty-five" to 45.0, "sixty" to 60.0,
        "um" to 1.0, "uma" to 1.0, "dois" to 2.0, "duas" to 2.0, "três" to 3.0, "tres" to 3.0, "quatro" to 4.0, "cinco" to 5.0,
        "seis" to 6.0, "sete" to 7.0, "oito" to 8.0, "nove" to 9.0, "dez" to 10.0, "doze" to 12.0, "quinze" to 15.0,
        "vinte" to 20.0, "trinta" to 30.0, "quarenta" to 40.0, "quarenta e cinco" to 45.0, "sessenta" to 60.0,
    )

    /** Too common outside times to stand for "one" before "second": "a second bowl". */
    private val ARTICLES = setOf("a", "an", "um", "uma", "one")

    private val UNIT_WORDS = mapOf(
        Unit.HOUR_UNIT to listOf("hours", "hour", "hrs", "hr", "horas", "hora", "h"),
        Unit.MINUTE_UNIT to listOf("minutes", "minute", "mins", "min", "minutos", "minuto"),
        Unit.SECOND_UNIT to listOf("seconds", "second", "secs", "sec", "segundos", "segundo", "seg", "s"),
    )
    private val UNIT_BY_WORD = UNIT_WORDS.flatMap { (unit, words) -> words.map { it to unit } }.toMap()

    private val AMOUNT = "(?:" + Amounts.SINGLE + "|" +
        NUMBER_WORDS.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) } + ")"
    private val UNIT_WORD = UNIT_BY_WORD.keys.sortedByDescending { it.length }.joinToString("|")

    private val PIECE = Regex(
        """(?<![\p{L}\d.,/:°])($AMOUNT)(\s+and\s+a\s+half|\s+e\s+meia)?(?:\s*(?:-|–|—|to|or|a|ou)\s*($AMOUNT))?[\s-]*($UNIT_WORD)""" +
            """(\s+(?:and\s+a\s+half|e\s+meia))?(?![\p{L}])""",
        RegexOption.IGNORE_CASE,
    )

    /** Half and quarter hours in words. */
    private val PHRASES = listOf(
        Regex("""(?<![\p{L}])(?:a\s+)?half(?:\s+an?)?[\s-]+hour(?![\p{L}])""", RegexOption.IGNORE_CASE) to 30 * MINUTE,
        Regex("""(?<![\p{L}])(?:a\s+)?quarter(?:\s+of\s+an)?[\s-]+hour(?![\p{L}])""", RegexOption.IGNORE_CASE) to 15 * MINUTE,
        Regex("""(?<![\p{L}])meia[\s-]+hora(?![\p{L}])""", RegexOption.IGNORE_CASE) to 30 * MINUTE,
    )

    private val JOIN = Regex("""^\s*(?:,|and|e|\+)?\s*$""", RegexOption.IGNORE_CASE)
    private val RANGE_JOIN = Regex("""^\s*(?:-|–|—|to|or|a|ou)\s*$""", RegexOption.IGNORE_CASE)
    private val MINUTES_AFTER_H = Regex("""^(\d{2})(?:\s*min(?:utos?)?)?(?![\d\p{L}])""")
    private val REPEAT = Regex("""(?:every|each|cada)\s+$""", RegexOption.IGNORE_CASE)

    private class Found(val range: IntRange, val lowMs: Long, val highMs: Long?, val unit: Unit?)

    fun find(text: String): List<TimerSpan> = merge(text, pieces(text)).map { TimerSpan(it.range, it.lowMs, it.highMs, TimerNames.name(text, it.range.first)) }

    private fun pieces(text: String): List<Found> {
        val phrases = PHRASES.flatMap { (regex, ms) -> regex.findAll(text).map { Found(it.range, ms, null, null) }.toList() }
        val taken = phrases.map { it.range }
        val written = PIECE.findAll(text).mapNotNull { piece(text, it) }.filter { f -> taken.none { f.range.first <= it.last && it.first <= f.range.last } }
        return (phrases + written).filterNot { REPEAT.containsMatchIn(text.substring(0, it.range.first)) }.sortedBy { it.range.first }
    }

    private fun piece(text: String, m: MatchResult): Found? {
        val word = m.groupValues[4].lowercase()
        val unit = UNIT_BY_WORD[word] ?: return null
        val lowToken = m.groupValues[1]
        if (unit == Unit.SECOND_UNIT && lowToken.lowercase() in ARTICLES) return null
        val half = if (m.groupValues[2].isNotEmpty() || m.groupValues[5].isNotEmpty()) 0.5 else 0.0
        val low = ((amount(lowToken) ?: return null) + half) * unit.ms
        val high = m.groupValues[3].takeIf { it.isNotEmpty() }?.let { amount(it) }?.times(unit.ms)?.takeIf { it > low }
        if (low <= 0) return null
        val hm = if (word == "h" && high == null) MINUTES_AFTER_H.find(text.substring(m.range.last + 1)) else null
        if (hm != null) {
            return Found(m.range.first..(m.range.last + hm.value.length), low.toLong() + hm.groupValues[1].toLong() * MINUTE, null, Unit.MINUTE_UNIT)
        }
        return Found(m.range, low.toLong(), high?.toLong(), unit)
    }

    private fun amount(token: String): Double? = NUMBER_WORDS[token.lowercase()] ?: Amounts.value(token)

    /** "1 hour 15 minutes" adds up; "30 minutes to 1 hour" is a range. */
    private fun merge(text: String, pieces: List<Found>): List<Found> {
        val merged = mutableListOf<Found>()
        for (next in pieces) {
            val last = merged.lastOrNull()
            val gap = last?.let { text.substring(it.range.last + 1, next.range.first) }
            when {
                last != null && gap != null && adds(last, next, gap) ->
                    merged[merged.lastIndex] = Found(last.range.first..next.range.last, last.lowMs + next.lowMs, null, next.unit)
                last != null && gap != null && RANGE_JOIN.matches(gap) && last.highMs == null && next.highMs == null && next.lowMs > last.lowMs ->
                    merged[merged.lastIndex] = Found(last.range.first..next.range.last, last.lowMs, next.lowMs, next.unit)
                else -> merged += next
            }
        }
        return merged
    }

    private fun adds(a: Found, b: Found, gap: String): Boolean {
        val big = a.unit ?: return false
        val small = b.unit ?: return false
        return JOIN.matches(gap) && a.highMs == null && b.highMs == null && small.ms < big.ms
    }
}

/**
 * Names a timer after what its sentence does: "Reduce the heat and simmer for 20 minutes" → "Simmer",
 * "Let the dough rest for 1 hour" → "Rest". Null when nothing fits, and the caller says "Step 3".
 */
internal object TimerNames {

    private val SENTENCE_END = charArrayOf('.', '!', '?', ';', ':', '\n')
    private val CLAUSE = Regex("""\s+(?:and|then|e|depois)\s+|,\s*""", RegexOption.IGNORE_CASE)
    private val WORD = Regex("""\p{L}[\p{L}'’-]*""")

    /** Before the action, after a comma took the space the clause split needs: ", then cool". */
    private val JOINERS = setOf("then", "and", "next", "now", "e", "depois")

    /** Openers with the action at the end: "let the dough rest", "deixe descansar". */
    private val LET = setOf("let", "leave", "allow", "deixe", "deixar")

    /** Words that set the scene instead of naming an action: the clause before says what's happening. */
    private val NOT_ACTIONS = setOf(
        "after", "before", "about", "around", "approximately", "in", "for", "within", "once", "when", "until", "another", "over", "on", "at",
        "covered", "uncovered", "stirring", "occasionally", "the", "a", "an", "it", "them",
        "após", "antes", "cerca", "em", "por", "durante", "até", "quando", "tampado", "tampada", "mexendo", "o", "os", "as", "mais",
    )

    /** Filler right before a duration. */
    private val FILLER = setOf(
        "for", "about", "around", "approximately", "another", "further", "to", "at", "least", "up", "more", "or", "so",
        "por", "durante", "cerca", "de", "mais", "uns", "umas", "aproximadamente",
    )

    fun name(text: String, spanStart: Int): String? {
        val before = text.substring(0, spanStart)
        val sentence = before.substring(before.lastIndexOfAny(SENTENCE_END) + 1)
        return CLAUSE.split(sentence).asReversed().firstNotNullOfOrNull(::action)?.replaceFirstChar { it.uppercase() }
    }

    private fun action(clause: String): String? {
        val words = WORD.findAll(clause).map { it.value }.dropWhile { it.lowercase() in JOINERS }.toList()
        val first = words.firstOrNull()?.lowercase() ?: return null
        return when (first) {
            in LET -> words.drop(1).lastOrNull { it.lowercase() !in FILLER }
            in NOT_ACTIONS -> null
            else -> words.first()
        }
    }
}
