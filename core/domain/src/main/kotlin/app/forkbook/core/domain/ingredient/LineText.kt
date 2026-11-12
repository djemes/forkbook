package app.forkbook.core.domain.ingredient

import java.util.concurrent.ConcurrentHashMap

/** Text clean-up and word lists the line parser shares, in English and Portuguese. */
internal object LineText {

    /** Sizes that pick a USDA portion ("1 large egg" → "large", 50 g). */
    val SIZES = listOf("extra-large", "extra large", "xl", "jumbo", "large", "big", "medium-sized", "medium", "small", "mini")

    /** Spoon modifiers that don't change the amount we count. */
    val MODIFIERS = listOf("heaping", "heaped", "rounded", "level", "scant", "generous", "good", "full", "packed", "firmly packed", "lightly packed")

    /** Portuguese says how full after the spoon: "2 colheres de sopa cheias". */
    val MODIFIERS_AFTER = listOf("bem cheias", "bem cheia", "cheias", "cheia", "rasas", "rasa", "generosas", "generosa")

    /** "To taste" in its forms: the line has no amount to scale. */
    val TO_TASTE_NOTES = listOf("to taste", "as needed", "as required", "if needed", "as desired", "a gosto", "quanto baste", "q.b.", "qb")

    /** Notes that mean "don't count this line" when it has no amount ("salt, to taste"). */
    val NO_AMOUNT_NOTES = TO_TASTE_NOTES + listOf(
        "for garnish", "to garnish", "for garnishing", "for serving", "to serve", "for decoration", "to decorate",
        "para decorar", "para servir", "para enfeitar", "para finalizar", "para acompanhar",
    )

    /** Notes that mean "don't count this line" even with an amount: little of it ends up in the food. */
    val NEVER_COUNTED_NOTES = listOf(
        "for frying", "for deep-frying", "for deep frying", "for shallow frying", "for greasing", "for the pan",
        "for brushing", "for dusting", "for rolling", "for the work surface", "for oiling",
        "para fritar", "para untar", "para polvilhar", "para pincelar", "para enfarinhar", "para a forma",
    )

    /** Seasonings that, without an amount, are "to taste" even when the line doesn't say so. */
    val SEASONINGS = setOf(
        "salt", "pepper", "black pepper", "salt and pepper", "salt & pepper", "kosher salt", "sea salt",
        "freshly ground black pepper", "ground black pepper", "salt and black pepper", "salt and freshly ground black pepper",
        "cooking spray", "nonstick cooking spray", "non-stick cooking spray", "nonstick spray", "ice", "ice cubes", "water",
        "sal", "pimenta", "pimenta-do-reino", "pimenta do reino", "sal e pimenta", "sal e pimenta-do-reino", "sal e pimenta do reino",
        "gelo", "cubos de gelo", "água", "agua",
    )

    /** Leading preparation words moved out of the name ("finely chopped onion" → "onion", prep "finely chopped"). */
    private val PREP_ADVERBS = listOf("finely", "roughly", "coarsely", "thinly", "thickly", "freshly", "lightly", "very finely")
    private val PREP_VERBS = listOf(
        "chopped", "diced", "minced", "sliced", "grated", "shredded", "melted", "softened", "beaten", "cubed", "peeled",
        "halved", "quartered", "mashed", "pitted", "deveined", "seeded", "julienned", "zested", "trimmed", "rinsed", "drained", "crumbled", "torn", "squeezed",
        "packed", "sifted", "toasted", "room temperature",
    )

    /**
     * Portuguese puts how it's cut after the food: "cebola picada", "tomates sem pele em cubos". A word with one of
     * these stems (picado, picada, picados, picadas) starts the preparation. Left out on purpose, since they name the
     * food: "moída" (carne moída), "cozido", "congelado", "seco".
     */
    private val PT_PREP_STEMS = listOf(
        "picad", "fatiad", "amassad", "cortad", "descascad", "espremid", "derretid", "peneirad", "batid", "triturad",
        "esmagad", "escorrid", "lavad", "amolecid", "laminad", "desfiad", "ralad", "cubad", "higienizad", "desossad",
    )
    private val PT_PREP = Regex("""^(?:${PT_PREP_STEMS.joinToString("|")})(?:o|a|os|as)$""")
    private val PT_PREP_ADVERBS = setOf("bem", "finamente", "grosseiramente", "levemente")
    private val PT_CUTS = setOf(
        "cubos", "cubinhos", "rodelas", "tiras", "tirinhas", "fatias", "pedaços", "pedacos", "lâminas", "laminas", "metades",
        "quartos", "gomos", "pétalas", "petalas", "juliana", "brunoise", "temperatura",
    )
    private val PT_WITHOUT = setOf("pele", "sementes", "semente", "casca", "caroço", "caroco", "osso", "ossos", "talo", "talos", "miolo")
    private val PT_SIZES = mapOf(
        "grande" to "large", "grandes" to "large", "média" to "medium", "médio" to "medium", "médias" to "medium", "médios" to "medium",
        "media" to "medium", "medio" to "medium", "medias" to "medium", "medios" to "medium",
        "pequena" to "small", "pequeno" to "small", "pequenas" to "small", "pequenos" to "small",
    )

    private val PT_SPOON = Regex(
        """(?<![\p{L}])(?:colher(?:es)?|col\.|c\.)\s*(?:\(\s*(?:de\s+)?(sopa|chá|cha)\s*\)|(?:de\s+)?(sopa|chá|cha)(?![\p{L}]))""",
        RegexOption.IGNORE_CASE,
    )
    private val PT_CUP = Regex(
        """(?<![\p{L}])(xícaras?|xicaras?|xíc\.|xic\.)\s*(?:\(\s*(?:de\s+)?(?:chá|cha)\s*\)|de\s+(?:chá|cha)(?=\s+de(?![\p{L}])))""",
        RegexOption.IGNORE_CASE,
    )

    private val BULLETS = Regex("""^[\s•·▢☐□◻■▪●○◦*–—-]+(?=\S)""")
    private val EMPTY_PARENS = Regex("""\(\s*\)""")
    private val SPACE_COMMA = Regex("""\s+,""")
    private val COMMAS = Regex(""",\s*,+""")
    private val SPACES = Regex("""\s+""")
    private val WIDE_SPACES = Regex("""[    ]""")

    /**
     * Patterns built from a word or phrase, compiled once each. Parsing a line used to compile one per word it tried,
     * which made cooking mode's first frame wait seconds on a long recipe (8.7). The keys are the parser's own lists.
     */
    private val leading = ConcurrentHashMap<String, Regex>()
    private val wholeWords = ConcurrentHashMap<String, Regex>()
    private val longestFirst = ConcurrentHashMap<List<String>, List<String>>()

    /** Unicode fraction slash, dashes and spaces made plain; bullets and checkbox glyphs dropped. */
    fun clean(line: String): String = line
        .replace('⁄', '/')
        .replace('∕', '/')
        .replace(WIDE_SPACES, " ")
        .replace(SPACES, " ")
        .trim()
        .let { text ->
            // A leading "-" before a digit is a bullet, never a negative amount.
            BULLETS.find(text)?.let { text.substring(it.range.last + 1) } ?: text
        }
        .trim()

    /**
     * Brazilian recipes name the spoon or cup in several ways: "colher (sopa)", "colheres de sopa", "col. (chá)",
     * "xícara (chá)". All become "colher de sopa", "colher de chá" or "xícara", which [UnitWords] knows.
     */
    fun portugueseMeasures(text: String): String {
        if (!text.contains("col", ignoreCase = true) && !text.contains("c.", ignoreCase = true) && !text.contains("x", ignoreCase = true)) return text
        val spoons = PT_SPOON.replace(text) { m ->
            val kind = m.groupValues[1].ifEmpty { m.groupValues[2] }.lowercase()
            if (kind == "sopa") "colher de sopa" else "colher de chá"
        }
        return PT_CUP.replace(spoons) { m -> if (m.groupValues[1].lowercase().endsWith("s")) "xícaras" else "xícara" }
    }

    /**
     * Splits Portuguese preparation off the end of [name]: "cebola média picada" → "cebola média", "picada". The first
     * word after the food that says how it's cut starts it.
     */
    fun splitTrailingPrep(name: String): Pair<String, String?> {
        val words = name.split(" ")
        if (words.size < 2) return name to null
        var at = -1
        for (i in 1 until words.size) {
            val w = words[i].lowercase().trimEnd(',')
            val next = words.getOrNull(i + 1)?.lowercase()?.trimEnd(',')
            val starts = PT_PREP.matches(w) ||
                w in PT_PREP_ADVERBS && next != null && PT_PREP.matches(next) ||
                w == "em" && next in PT_CUTS ||
                w == "sem" && next in PT_WITHOUT
            if (starts) {
                at = i
                break
            }
        }
        if (at < 0) return name to null
        return words.take(at).joinToString(" ") to words.drop(at).joinToString(" ")
    }

    /** A Portuguese size word at the end of [name] ("cebola grande"): the name without it, and the size in the parser's words. */
    fun splitTrailingSize(name: String): Pair<String, String?> {
        val cut = name.lastIndexOf(' ')
        if (cut <= 0) return name to null
        val size = PT_SIZES[name.substring(cut + 1).lowercase()] ?: return name to null
        return name.substring(0, cut).trim() to size
    }

    /** Splits leading preparation words off [name]. "freshly ground" stays only before "pepper" ("ground beef" is a food). */
    fun splitLeadingPrep(name: String): Pair<String, String?> {
        val words = name.split(" ")
        var i = 0
        while (i < words.size - 1) {
            val w = words[i].lowercase().trimEnd(',')
            val isAdverb = w in PREP_ADVERBS
            val isVerb = w in PREP_VERBS
            val isFreshlyGround = w == "ground" && i > 0 && words[i - 1].equals("freshly", ignoreCase = true)
            if (!isAdverb && !isVerb && !isFreshlyGround) break
            i++
        }
        if (i == 0) return name to null
        val prep = words.take(i).joinToString(" ").trimEnd(',')
        return words.drop(i).joinToString(" ") to prep
    }

    /** Adjectives people separate with commas: "boneless, skinless chicken" is one name. */
    private val COMMA_ADJECTIVES = setOf("boneless", "skinless", "bone-in", "skin-on", "seedless", "unsalted", "salted", "low-sodium", "reduced-fat", "fat-free", "organic")

    fun joinCommaAdjectives(text: String): String {
        var out = text
        while (true) {
            val comma = out.indexOf(',')
            if (comma < 0) return out
            val head = out.substring(0, comma).trim()
            val lastWord = head.substringAfterLast(' ').lowercase()
            val isAdjectiveList = head.split(" ").all { it.lowercase() in COMMA_ADJECTIVES }
            if (lastWord !in COMMA_ADJECTIVES || !isAdjectiveList) return out
            out = head + " " + out.substring(comma + 1).trim()
        }
    }

    /** The first of [words] at the start of [text] (as a canonical size: "big" → "large") and the text after it. */
    fun readWord(text: String, words: List<String>): Pair<String?, String?> {
        for (w in longestFirst.getOrPut(words) { words.sortedByDescending { it.length } }) {
            val pattern = leading.getOrPut(w) { Regex("""^${Regex.escape(w)}(?![\p{L}])\s*""", RegexOption.IGNORE_CASE) }
            val m = pattern.find(text) ?: continue
            val canonical = when (val dashed = w.replace(" ", "-")) {
                "big" -> "large"
                "xl" -> "extra-large"
                else -> dashed
            }
            return canonical to text.substring(m.range.last + 1)
        }
        return null to null
    }

    fun skipWords(text: String, words: List<String>): String {
        var rest = text
        while (true) {
            val (word, after) = readWord(rest, words)
            if (word == null || after == null) return rest
            rest = after
        }
    }

    /** Removes [phrase] (whole words, any case) from [text]; returns the rest and whether it was there. */
    fun remove(text: String, phrase: String): Pair<String, Boolean> {
        val r = wholeWords.getOrPut(phrase) { Regex("""(?<![\p{L}])${Regex.escape(phrase)}(?![\p{L}])""", RegexOption.IGNORE_CASE) }
        if (!r.containsMatchIn(text)) return text to false
        return tidy(r.replace(text, " ")) to true
    }

    /** Collapses spaces and stray punctuation left behind after removing words. */
    fun tidy(text: String): String = text
        .replace(EMPTY_PARENS, " ")
        .replace(SPACE_COMMA, ",")
        .replace(COMMAS, ",")
        .replace(SPACES, " ")
        .trim()
        .trim(',', ';', '-', ' ', '–')
        .trim()
}
