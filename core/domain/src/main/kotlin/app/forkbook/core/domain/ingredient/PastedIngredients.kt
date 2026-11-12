package app.forkbook.core.domain.ingredient

/**
 * "Paste ingredients" in the editor (Phase 8.17b): free text, one ingredient per line, read by the rules with no AI
 * (CLAUDE.md rule 3). Bullets and list numbers go; a line that reads like a heading becomes a group; a line the rules
 * aren't sure of is marked for a look. The words of each line are otherwise kept as pasted (rule 13).
 */
object PastedIngredients {

    data class Line(
        val text: String,
        /** "For the sauce:": a group's heading, without its colon. */
        val heading: Boolean = false,
        /** The splitter isn't sure what the line says: the user checks it before adding. */
        val ambiguous: Boolean = false,
    )

    private val NUMBERED = Regex("""^\d{1,2}[.)]\s+(?=\S)""")

    /** A list's own title, which heads the paste but isn't a group. */
    private val TITLES = setOf("ingredients", "ingredient", "ingredientes", "ingrediente", "you will need", "você vai precisar", "voce vai precisar")

    fun read(text: String): List<Line> = text.lines().mapNotNull { raw ->
        val line = LineText.clean(raw).let { NUMBERED.find(it)?.let { m -> it.substring(m.range.last + 1) } ?: it }.trim()
        when {
            line.isEmpty() -> null
            HeadingLines.label(line).lowercase() in TITLES -> null
            HeadingLines.looksLikeHeading(line) -> Line(HeadingLines.label(line), heading = true)
            else -> Line(line, ambiguous = IngredientSplitter.split(line).ambiguous)
        }
    }

    /** One line read again after the user fixed it. */
    fun reread(text: String): Line = read(text).firstOrNull()?.takeIf { !it.heading } ?: Line(text.trim(), ambiguous = IngredientSplitter.split(text).ambiguous)
}
