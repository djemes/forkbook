package app.forkbook.core.importer

/** Prep, cook and total minutes, as a recipe's text states them. Null where it doesn't say. */
data class StatedTimes(val prepMin: Int? = null, val cookMin: Int? = null, val totalMin: Int? = null)

/**
 * Reads a recipe's time lines by rules (CLAUDE.md rule 3): "Prep 15 min · Cook 50 min", "Ready in 30 min",
 * "Cook time: 1 hr 10 min", "Preparo 1 h", "Forno 25 min". Only short labels, never a step: the number comes right after
 * the word, and the line doesn't end a sentence ("Cook 5 minutes, stirring." is a step).
 */
object RecipeTimes {
    private val LABEL = Regex(
        """(?i)\b(prep(?:aration)?(?: time)?|cook(?:ing)?(?: time)?|bake|baking|total(?: time)?|ready in|takes|preparo|cozimento|forno|tempo total|pronto em)""" +
            """\s*:?\s*((?:\d+(?:[.,]\d+)?\s*(?:hours?|hrs?|h|minutes?|mins?|m|horas?|minutos?)\b[\s,]*(?:and\s+|e\s+)?)+)""",
    )
    private val PART = Regex("""(?i)(\d+(?:[.,]\d+)?)\s*(hours?|hrs?|h|horas?|minutes?|mins?|m|minutos?)\b""")
    private val SENTENCE_END = Regex("""[.!?]$""")
    private const val MAX_LINE = 80
    private const val MINUTES_PER_HOUR = 60

    fun read(text: String): StatedTimes {
        var times = StatedTimes()
        text.lines().map { it.trim() }.filter { it.length <= MAX_LINE && !SENTENCE_END.containsMatchIn(it) }.forEach { line ->
            LABEL.findAll(line).forEach { m ->
                val minutes = minutes(m.groupValues[2]) ?: return@forEach
                times = when (m.groupValues[1].lowercase()) {
                    "prep", "preparation", "prep time", "preparation time", "preparo" -> times.copy(prepMin = times.prepMin ?: minutes)
                    "total", "total time", "ready in", "takes", "tempo total", "pronto em" -> times.copy(totalMin = times.totalMin ?: minutes)
                    else -> times.copy(cookMin = times.cookMin ?: minutes)
                }
            }
        }
        return times
    }

    /** "1 hr 10 min" → 70. */
    private fun minutes(span: String): Int? {
        val total = PART.findAll(span).sumOf { part ->
            val n = part.groupValues[1].replace(',', '.').toDoubleOrNull() ?: 0.0
            if (part.groupValues[2].lowercase().startsWith("h")) n * MINUTES_PER_HOUR else n
        }
        return total.toInt().takeIf { it > 0 }
    }
}
