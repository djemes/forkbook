package app.forkbook.core.domain.ingredient

/** Notes, preparation and "or" alternatives in the name part of a line. */
internal object LineNotes {

    data class Notes(val name: String, val prep: List<String>, val optional: Boolean, val noAmountNote: Boolean, val neverCounted: Boolean)

    private val PLUS_MORE = Regex(""",?\s*(plus|and) (more|extra)\b.*$""", RegexOption.IGNORE_CASE)
    private val OR_ALT = Regex("""\s+or\s+(?!so\b|more\b|less\b|to taste\b)""", RegexOption.IGNORE_CASE)

    /** Nouns two choices share: "chicken or vegetable broth" is chicken broth, but "honey or maple syrup" is honey. */
    private val SHARED_NOUNS = setOf(
        "broth", "stock", "oil", "vinegar", "milk", "cream", "cheese", "flour", "sugar", "beans", "rice", "pasta",
        "wine", "juice", "butter", "yogurt", "sauce", "noodles", "thighs", "breasts", "onion", "onions", "peppers",
    )

    fun read(text: String): Notes {
        var rest = text
        val prep = mutableListOf<String>()
        // "plus more for dusting" is a note on a counted line, so it goes before the "for …" notes.
        PLUS_MORE.find(rest)?.let {
            prep += it.value.trim(',', ' ')
            rest = rest.removeRange(it.range)
        }
        val never = removeAll(rest, LineText.NEVER_COUNTED_NOTES, prep).also { rest = it.first }.second
        val noAmount = removeAll(rest, listOf("or to taste", "or more to taste") + LineText.NO_AMOUNT_NOTES, prep).also { rest = it.first }.second
        for (phrase in listOf("or more", "if desired")) {
            val (r, found) = LineText.remove(rest, phrase)
            if (found && r.isNotBlank()) rest = r
        }
        val (r, optional) = LineText.remove(rest, "optional")
        return Notes(LineText.tidy(r), prep, optional, noAmount, never)
    }

    private fun removeAll(text: String, phrases: List<String>, prep: MutableList<String>): Pair<String, Boolean> {
        var rest = text
        var any = false
        for (phrase in phrases) {
            val (r, found) = LineText.remove(rest, phrase)
            if (found) {
                rest = r
                any = true
                prep += phrase.removePrefix("or ")
            }
        }
        return rest to any
    }

    /** Only an "or" in the name, before any comma: "milk or cream, warmed" → "milk, warmed" and "cream". */
    fun splitAlternative(text: String): Pair<String, String?> {
        val commaAt = text.indexOf(',').let { if (it < 0) text.length else it }
        val m = OR_ALT.find(text.substring(0, commaAt)) ?: return text to null
        val first = text.substring(0, m.range.first).trim()
        val alt = text.substring(m.range.last + 1, commaAt).trim()
        if (first.isBlank() || alt.isBlank()) return text to null
        val altWords = alt.split(" ")
        val borrows = !first.contains(' ') && altWords.size >= 2 && altWords.last().lowercase() in SHARED_NOUNS
        val core = if (borrows) "$first ${altWords.drop(1).joinToString(" ")}" else first
        return core + text.substring(commaAt) to alt
    }

    /** "onion, finely chopped" and "finely chopped onion" both give "onion" and its preparation. */
    fun splitPreparation(input: String): Pair<String, List<String>> {
        val text = LineText.joinCommaAdjectives(input)
        val comma = text.indexOf(',')
        val head = if (comma < 0) text else text.substring(0, comma)
        val tail = if (comma < 0) null else LineText.tidy(text.substring(comma + 1))
        val (name, leadPrep) = LineText.splitLeadingPrep(head.trim())
        return LineText.tidy(name) to listOfNotNull(leadPrep, tail?.ifBlank { null })
    }
}
