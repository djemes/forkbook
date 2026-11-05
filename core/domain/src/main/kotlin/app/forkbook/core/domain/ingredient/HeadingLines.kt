package app.forkbook.core.domain.ingredient

import app.forkbook.core.model.Ingredient

/**
 * Ingredient lines that read like a group's heading ("Toppings", "For the sauce:"), left as lines by an import from
 * before groups were read (Phase 8.8). The recipe page offers to make one a section; nothing changes without a tap.
 * In English and Portuguese, like the import rules.
 */
object HeadingLines {
    private const val MAX_CHARS = 40
    private const val MAX_WORDS = 5
    private const val MIN_CAPS_LETTERS = 3

    private val LEADS = listOf("for the ", "for ", "para o ", "para a ", "para os ", "para as ", "para ")
    private val ARTICLES = listOf("the ", "o ", "a ", "os ", "as ")
    private val DIGIT = Regex("""\d""")

    /** Whole lines that name a part of a recipe rather than a food. */
    private val WORDS = setOf(
        "topping", "toppings", "garnish", "garnishes", "sauce", "dressing", "filling", "frosting", "icing", "glaze", "marinade",
        "dough", "crust", "base", "batter", "assembly", "spice mix", "spice rub", "to serve", "to finish", "to garnish", "for serving",
        "cobertura", "recheio", "molho", "massa", "calda", "marinada", "montagem", "decoração", "finalização", "tempero",
        "para servir", "para finalizar", "para decorar",
    )

    /** "Toppings", "For the sauce:", "MASSA": short, no amount, no digits, and a heading by its words or its look. */
    fun looksLikeHeading(text: String): Boolean {
        val line = text.trim()
        if (line.length !in 2..MAX_CHARS || DIGIT.containsMatchIn(line)) return false
        val bare = label(line)
        if (bare.none { it.isLetter() } || bare.split(' ').count { it.isNotBlank() } > MAX_WORDS) return false
        val parsed = IngredientLineParser.parse(line)
        if (parsed.quantity != null || parsed.statedGrams != null) return false
        val lower = bare.lowercase()
        val letters = bare.filter { it.isLetter() }
        return line.endsWith(':') ||
            LEADS.any { lower.startsWith(it) && lower.length > it.length + 2 } ||
            (letters.length >= MIN_CAPS_LETTERS && letters.none { it.isLowerCase() }) ||
            ARTICLES.fold(lower) { acc, article -> acc.removePrefix(article) } in WORDS
    }

    /** The heading's words, without the colon: "For the sauce:" → "For the sauce". */
    fun label(text: String): String = text.trim().trimEnd(':', ' ', '：').trim()

    /**
     * The lines of [ingredients] a hint can be about: a heading by its look, with a line after it in the same group
     * for the section to hold. A heading as the last line has nothing to head.
     */
    fun candidates(ingredients: List<Ingredient>): List<Ingredient> = ingredients.withIndex().filter { (i, line) ->
        val next = ingredients.getOrNull(i + 1)
        next != null && next.groupLabel == line.groupLabel && looksLikeHeading(line.originalText)
    }.map { it.value }

    /**
     * [ingredients] with the line [id] made a section: it goes, and the lines after it that were in its group are in
     * a group named after it. Lines before it, and later groups, stay as they are. Unchanged when [id] isn't there.
     */
    fun makeSection(ingredients: List<Ingredient>, id: String): List<Ingredient> {
        val index = ingredients.indexOfFirst { it.id == id }
        if (index < 0) return ingredients
        val heading = ingredients[index]
        val name = label(heading.originalText)
        var inRun = true
        return ingredients.withIndex().mapNotNull { (i, line) ->
            when {
                i < index -> line
                i == index -> null
                inRun && line.groupLabel == heading.groupLabel -> line.copy(groupLabel = name)
                else -> {
                    inRun = false
                    line
                }
            }
        }
    }
}
