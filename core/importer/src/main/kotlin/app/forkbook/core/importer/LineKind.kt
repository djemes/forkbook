package app.forkbook.core.importer

/** What a line of a cookbook is, for [CookbookSegmenter]. [isStep]: it belongs to a method. */
internal enum class LineKind(val isStep: Boolean = false) {
    INGREDIENTS_HEADING,
    STEPS_HEADING(isStep = true),
    HEADING,
    INGREDIENT,
    STEP(isStep = true),
    SENTENCE(isStep = true),
    YIELD,
    TIME,
    OTHER,
    ;

    /** Can be inside a block of ingredients: not a step, and not the start of the next block. */
    val inBlock: Boolean get() = !isStep && this != INGREDIENTS_HEADING
}

/** The rules that tell a cookbook's lines apart, in English and Portuguese. */
internal object LineKinds {
    private val TIME = Regex(
        """(?i)^\W*(?:prep(?:aration)?(?: time)?|cook(?:ing)?(?: time)?|bake|baking|ready in|total(?: time)?|active|takes|time|chill|rest|""" +
            """preparo|tempo(?: de preparo)?|cozimento|forno|pronto em)\b\s*(?:time)?\s*[:·-]?\s*(?:about\s+|cerca de\s+)?\d.*$""",
    )
    private val YIELD = Regex("""(?i)^\W*(?:serves?|servings?|makes|yields?|for \d|rende|rendimento|porç(?:ão|ões)|\d+\s+(?:servings|porções))\b.{0,40}$""")
    private val DOT_LEADER = Regex("""\.{4,}|…{2,}""")
    private val LETTER = Regex("""\p{L}""")
    val SENTENCE_END = Regex("""[.!?…]["”')]*$""")
    private val SMALL_WORDS = setOf(
        "a", "an", "and", "the", "of", "with", "in", "on", "for", "to", "or", "de", "da", "do", "das", "dos", "e", "com", "em", "à", "ao", "no", "na",
    )
    const val MAX_HEADING = 40
    private const val MAX_TITLE_WORDS = 12
    private const val SENTENCE_CHARS = 60
    private const val SENTENCE_WORDS = 4
    private const val TITLE_CASE_SHARE = 0.6

    fun kind(line: String): LineKind = labelKind(line) ?: when {
        TextRecipe.NUMBERED.containsMatchIn(line) -> LineKind.STEP
        TextRecipe.readsAsIngredient(line) -> LineKind.INGREDIENT
        isSentence(line) -> LineKind.SENTENCE
        else -> LineKind.OTHER
    }

    /** A short label: a time, a yield, or a heading. "Cook 15 min" is a time; "Cook 5 minutes, stirring." is a step. */
    private fun labelKind(line: String): LineKind? {
        val short = line.length <= SENTENCE_CHARS
        val heading = line.length <= MAX_HEADING
        return when {
            short && TIME.matches(line) && !SENTENCE_END.containsMatchIn(line) -> LineKind.TIME
            short && YIELD.matches(line) -> LineKind.YIELD
            heading && TextRecipe.INGREDIENTS.matches(line) -> LineKind.INGREDIENTS_HEADING
            heading && TextRecipe.STEPS.matches(line) -> LineKind.STEPS_HEADING
            heading && TextRecipe.STOP.matches(line) -> LineKind.HEADING
            else -> null
        }
    }

    private fun isSentence(line: String): Boolean {
        val words = line.split(' ').count { it.isNotBlank() }
        return line.length > SENTENCE_CHARS || (SENTENCE_END.containsMatchIn(line) && words >= SENTENCE_WORDS)
    }

    /** Short, starting with a capital or a digit, not ending a clause, not a contents line with dots. */
    fun titleShape(text: String): Boolean {
        val words = text.split(' ').filter { it.isNotBlank() }
        return text.length in 2..TextRecipe.MAX_TITLE && words.size <= MAX_TITLE_WORDS && LETTER.containsMatchIn(text) &&
            text.last() !in ".,;:" && !DOT_LEADER.containsMatchIn(text) && (text.first().isUpperCase() || text.first().isDigit())
    }

    /** "Roasted Tomato Soup", "SOPA DE FEIJÃO": a title by its look, small words aside. */
    fun titleCase(text: String): Boolean {
        val words = text.split(' ').filter { w -> w.any { it.isLetter() } }
        if (words.isEmpty()) return false
        if (text.none { it.isLowerCase() }) return true
        val big = words.filter { it.lowercase() !in SMALL_WORDS }
        return big.size > 1 && big.count { it.first().isUpperCase() } >= big.size * TITLE_CASE_SHARE
    }
}
