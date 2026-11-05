package app.forkbook.core.domain.ingredient

/**
 * Turns an ingredient name into the keys used for match memory, synonyms and search: lowercase, no
 * punctuation, last word singular. English rules; other languages add theirs later.
 */
object IngredientNames {

    private val IRREGULAR = mapOf(
        "leaves" to "leaf", "halves" to "half", "loaves" to "loaf", "knives" to "knife", "wolves" to "wolf",
        "potatoes" to "potato", "tomatoes" to "tomato", "mangoes" to "mango", "avocadoes" to "avocado",
        "anchovies" to "anchovy", "cherries" to "cherry", "berries" to "berry",
    )

    /** Words whose final "s" isn't a plural. */
    private val UNCOUNTABLE = setOf(
        "molasses", "hummus", "couscous", "asparagus", "swiss", "grits", "brussels", "jus", "citrus", "octopus",
        "bass", "glass", "watercress", "cress", "lemongrass", "series", "species", "greens",
    )

    /** Words that describe but don't identify a food, dropped for the second lookup ("fresh basil" → "basil"). */
    private val DESCRIPTORS = setOf(
        "fresh", "freshly", "large", "medium", "small", "extra-large", "jumbo", "ripe", "organic", "good", "quality",
        "good-quality", "high-quality", "homemade", "store-bought", "storebought", "best", "pure", "natural",
        "whole", "raw", "plain", "regular", "baby", "young", "new", "cold", "warm", "hot", "lukewarm", "room-temperature",
    )

    /** Words FTS shouldn't require: they rarely appear in USDA names. */
    private val SEARCH_STOP = setOf("and", "or", "of", "the", "a", "an", "with", "in", "for", "to", "into", "about") + DESCRIPTORS

    private val PARENS = Regex("""\([^)]*\)""")
    private val NOT_WORD = Regex("""[^\p{L}\p{N}%&'\- ]""")
    private val SPACES = Regex("""\s+""")
    private val SIBILANT_ES = Regex("""(ch|sh|x|ss|z)es$""")
    private val SIBILANT = Regex("""(ch|sh|x|ss|z)$""")
    private val CONSONANT_Y = Regex("""[^aeiou]y$""")

    /** "Roma Tomatoes" → "roma tomato". */
    fun normalize(name: String): String {
        val words = name.lowercase()
            .replace(PARENS, " ")
            .replace(NOT_WORD, " ")
            .split(SPACES)
            .filter { it.isNotBlank() && it != "-" }
        if (words.isEmpty()) return ""
        return (words.dropLast(1) + singular(words.last())).joinToString(" ")
    }

    fun singular(word: String): String {
        val w = word.lowercase()
        IRREGULAR[w]?.let { return it }
        return when {
            w in UNCOUNTABLE || w.length <= 3 -> w
            w.endsWith("ies") -> w.dropLast(3) + "y"
            w.endsWith("oes") -> w.dropLast(2)
            SIBILANT_ES.containsMatchIn(w) -> w.dropLast(2)
            w.endsWith("ss") || w.endsWith("us") || w.endsWith("is") -> w
            w.endsWith("s") -> w.dropLast(1)
            else -> w
        }
    }

    /** [name] with its last word agreeing with [count] ("onion" at 2 → "onions", "eggs" at 1 → "egg"), keeping its case. */
    fun agree(name: String, count: Double): String {
        val cut = name.lastIndexOf(' ') + 1
        val last = name.substring(cut)
        val one = singular(last)
        return name.substring(0, cut) + when {
            count <= 1.0 -> if (one.equals(last, ignoreCase = true)) last else one
            one.equals(last, ignoreCase = true) -> plural(last)
            else -> last
        }
    }

    private fun plural(word: String): String {
        val w = word.lowercase()
        return when {
            w in UNCOUNTABLE -> word
            IRREGULAR.containsValue(w) -> IRREGULAR.entries.first { it.value == w }.key
            SIBILANT.containsMatchIn(w) -> word + "es"
            CONSONANT_Y.containsMatchIn(w) -> word.dropLast(1) + "ies"
            w.length <= 2 || w.endsWith("s") -> word
            else -> word + "s"
        }
    }

    /**
     * Keys to try in order: the whole name, then without descriptors, then the last two words and the last
     * word ("smoked sweet paprika" → "sweet paprika" → "paprika"). Duplicates removed.
     */
    fun lookupKeys(name: String): List<String> {
        val full = normalize(name)
        if (full.isBlank()) return emptyList()
        val words = full.split(" ")
        val plain = words.filter { it !in DESCRIPTORS }.joinToString(" ")
        val tails = listOfNotNull(
            words.takeLast(2).takeIf { words.size > 2 }?.joinToString(" "),
            plain.split(" ").takeLast(2).takeIf { it.size == 2 }?.joinToString(" "),
        )
        return (listOf(full, plain) + tails).filter { it.isNotBlank() }.distinct()
    }

    /** Words a food search should contain, singular ("boneless skinless chicken thighs" → boneless, skinless, chicken, thigh). */
    fun searchWords(name: String): List<String> = normalize(name)
        .split(" ")
        .map { it.trim('\'', '-') }
        .filter { it.length > 1 && it !in SEARCH_STOP && it.any(Char::isLetter) }
        .map(::singular)
        .distinct()

    /** The head noun: the last search word ("red bell pepper" → "pepper"). */
    fun headWord(name: String): String? = searchWords(name).lastOrNull()
}
