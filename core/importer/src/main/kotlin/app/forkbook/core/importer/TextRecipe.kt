package app.forkbook.core.importer

import app.forkbook.core.domain.ingredient.IngredientLineParser
import app.forkbook.core.model.DraftIngredient
import app.forkbook.core.model.DraftStep
import app.forkbook.core.model.RecipeDraft

/**
 * Finds a recipe in plain text by rules, with no AI (CLAUDE.md rule 3): a pasted recipe, a caption, a page with no
 * recipe data. Reads "Ingredients" and "Method" headings in English and Portuguese, and failing those, lines that start
 * with an amount followed by numbered or sentence-like lines. Null when the text doesn't hold both parts.
 */
object TextRecipe {

    internal val INGREDIENTS = Regex("""(?i)^\W*(?:ingredients?|ingredientes?|what you(?:'|’)ll need|you(?:'|’)ll need|you will need)\b.*$""")
    internal val STEPS = Regex("""(?i)^\W*(?:instructions?|directions?|method|preparation|how to make(?: it)?|steps?|modo de (?:preparo|fazer)|preparo|como fazer)\b.*$""")
    internal val STOP = Regex("""(?i)^\W*(?:notes?|tips?|nutrition|storage|dicas?|observaç(?:ão|ões))\b.*$""")
    internal val SERVES = Regex("""(?i)\b(?:serves?|makes|yields?|rende|porç(?:ão|ões))\b\D{0,12}(\d+)""")
    private val BULLET = Regex("""^\s*(?:[-*•·▪◦–—]|\d{1,2}[.)]|[✅✔☑▶➡👉])\s*""")
    internal val NUMBERED = Regex("""^\s*\d{1,2}[.)]\s+""")
    private val HASHTAGS = Regex("""(?:^|\s)#[\p{L}\p{N}_]+""")
    private val LINK = Regex("""https?://\S+""")
    private const val MIN_INGREDIENTS = 2
    private val AMOUNT = Regex(
        """(?i)(?<![\p{L}\d])\d+(?:[.,/]\d+)?\s*(?:g|kg|ml|l|oz|lbs?|cups?|tbsp|tsp|tablespoons?|teaspoons?|x[ií]caras?|colher(?:es)?|gramas?)(?![\p{L}])""",
    )

    fun read(text: String, title: String? = null): RecipeDraft? {
        val lines = text.lines().map { HASHTAGS.replace(LINK.replace(it, ""), "").trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return null
        val found = byHeadings(lines) ?: byShape(lines) ?: return null
        if (found.ingredients.size < MIN_INGREDIENTS || found.steps.isEmpty()) return null
        val times = RecipeTimes.read(text)
        return RecipeDraft(
            title = title ?: found.title,
            servings = SERVES.find(text)?.groupValues?.get(1)?.toDoubleOrNull()?.takeIf { it > 0 },
            prepMin = times.prepMin,
            cookMin = times.cookMin,
            totalMin = times.totalMin,
            ingredients = found.ingredients.map { DraftIngredient(clean(it)) },
            steps = found.steps.map { DraftStep(clean(it)) },
        )
    }

    /**
     * Whether [text] reads like a recipe the rules couldn't take apart, so it's worth an AI's read (CLAUDE.md rule 3):
     * an "Ingredients" heading, or at least two amounts of something ("200 g flour", "2 cups of milk").
     */
    fun looksLikeRecipe(text: String): Boolean {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.any { INGREDIENTS.matches(it) }) return true
        if (lines.count(::readsAsIngredient) >= MIN_INGREDIENTS) return true
        return AMOUNT.findAll(text).count() >= MIN_INGREDIENTS
    }

    /** A title worth using for [text] when no recipe is found in it: its first short line. */
    fun firstLine(text: String): String? =
        text.lines().map { HASHTAGS.replace(LINK.replace(it, ""), "").trim() }.firstOrNull { it.length in 1..MAX_TITLE }

    private class Found(val title: String?, val ingredients: List<String>, val steps: List<String>)

    private fun byHeadings(lines: List<String>): Found? {
        val start = lines.indexOfFirst { INGREDIENTS.matches(it) }
        if (start < 0) return null
        val steps = (start + 1 until lines.size).firstOrNull { STEPS.matches(lines[it]) } ?: return null
        val end = (steps + 1 until lines.size).firstOrNull { STOP.matches(lines[it]) } ?: lines.size
        return Found(lines.take(start).firstOrNull { it.length <= MAX_TITLE }, lines.subList(start + 1, steps), lines.subList(steps + 1, end))
    }

    /** No headings: a run of lines that read as ingredients, then the lines after it as steps. */
    private fun byShape(lines: List<String>): Found? {
        // The first run of two: a headnote line with "half an hour" in it isn't the list.
        val start = lines.indices.firstOrNull { readsAsIngredient(lines[it]) && lines.getOrNull(it + 1)?.let(::readsAsIngredient) == true }
            ?: lines.indexOfFirst(::readsAsIngredient)
        if (start < 0) return null
        val end = (start until lines.size).firstOrNull { !readsAsIngredient(lines[it]) } ?: return null
        val steps = lines.drop(end).filter { NUMBERED.containsMatchIn(it) || it.length >= MIN_STEP }
        return Found(lines.take(start).firstOrNull { it.length <= MAX_TITLE }, lines.subList(start, end), steps)
    }

    internal fun readsAsIngredient(line: String): Boolean {
        val text = clean(line)
        // A bare number ("16", a contents page's column read by OCR) has no food in it.
        return !NUMBERED.containsMatchIn(line) && text.length <= MAX_INGREDIENT && text.any { it.isLetter() } && !isSentence(text) &&
            IngredientLineParser.parse(text).quantity != null
    }

    /** "A soup that is ready in half an hour." An ingredient line doesn't end a sentence of six words or more. */
    private fun isSentence(text: String) = text.endsWith('.') && text.split(' ').count { it.isNotBlank() } >= SENTENCE_WORDS

    private fun clean(line: String): String = BULLET.replace(line, "").trim()

    internal const val MAX_TITLE = 80
    private const val MAX_INGREDIENT = 90
    private const val MIN_STEP = 25
    private const val SENTENCE_WORDS = 6
}
