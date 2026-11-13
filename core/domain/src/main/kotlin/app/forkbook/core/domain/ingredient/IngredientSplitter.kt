package app.forkbook.core.domain.ingredient

import app.forkbook.core.domain.shopping.Aisles
import app.forkbook.core.model.Aisle
import app.forkbook.core.model.BuyItem
import app.forkbook.core.model.IngredientParts
import app.forkbook.core.model.MeasureUnit

/**
 * An ingredient line in its parts (recipe format 2, Phase 8.17): what [IngredientLineParser] reads, and beyond it the
 * note, the alternatives, a canonical name, an aisle and what to buy.
 */
data class SplitIngredient(
    val quantity: Double?,
    val quantityMax: Double?,
    val unit: MeasureUnit?,
    val unitRaw: String?,
    /** The food as written, without amount or preparation ("Garlic cloves", "EVOO"). */
    val name: String,
    /** Lowercase and singular, with abbreviations written out and no brand or preparation ("extra virgin olive oil"). */
    val canonicalName: String,
    val preparation: String?,
    /** A remark that is neither the food nor how it's cut: "I like Lundberg White Jasmine Rice". */
    val note: String?,
    /** What can be used in its place, as written. */
    val alternatives: List<String>,
    val isOptional: Boolean,
    val toTaste: Boolean,
    /** Left out of nutrition (NUT-4). */
    val notCounted: Boolean,
    /** Null when the rules don't know: the shopping list still asks its own memory. */
    val aisle: Aisle?,
    val buy: BuyItem?,
    /** How sure the rules are, 0 to 1. Below [IngredientSplitter.AMBIGUOUS_BELOW] the line needs a look. */
    val confidence: Double,
) {
    val ambiguous: Boolean get() = confidence < IngredientSplitter.AMBIGUOUS_BELOW

    /** These parts as a line carries them. */
    fun toParts() = IngredientParts(
        quantity = quantity,
        quantityMax = quantityMax,
        unit = unit,
        name = canonicalName.ifBlank { null },
        preparation = preparation,
        note = note,
        optional = isOptional,
        toTaste = toTaste,
        alternatives = alternatives,
        aisle = aisle,
        buy = buy,
    )
}

/**
 * Splits an ingredient line by rules, in English and Portuguese, with no AI (CLAUDE.md rule 3). It's what gives a line
 * its parts when the source didn't: a web page's schema.org lines, pasted text, a line typed in the editor. The line's
 * own text is never changed (rule 13).
 */
object IngredientSplitter {
    const val AMBIGUOUS_BELOW = 0.6

    fun split(line: String): SplitIngredient {
        val parsed = IngredientLineParser.parse(line)
        val notes = mutableListOf<String>()
        val alternatives = mutableListOf<String>()
        parsed.alternative?.let { alternatives += it }
        readParentheticals(line, notes, alternatives)

        val (name, nameNote) = cutNameNote(parsed.name)
        nameNote?.let { notes += it }
        val preparation = sortPreparation(parsed.preparation, notes, alternatives)

        val (canonical, unit) = unitAfter(IngredientNames.canonical(name), parsed.unit)
        val aisle = Aisles.guess(canonical.ifEmpty { name }, unit, preparation).takeIf { it != Aisle.OTHER }
        return SplitIngredient(
            quantity = parsed.quantity,
            quantityMax = parsed.quantityMax,
            unit = unit,
            unitRaw = parsed.unitRaw,
            name = name,
            canonicalName = canonical,
            preparation = preparation,
            note = notes.joinToString("; ").ifBlank { null },
            alternatives = alternatives.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() },
            isOptional = parsed.isOptional,
            toTaste = parsed.toTaste,
            notCounted = parsed.notCounted,
            aisle = aisle,
            buy = BuyRules.of(canonical, parsed.quantity, parsed.quantityMax, unit),
            confidence = confidence(line, parsed, name, canonical),
        )
    }

    /**
     * [given], the parts a source wrote for [line], with what it left out read from the line by the rules. What the
     * source said always stands. An amount is one thing: when it's given, the line's own unit isn't put beside it.
     * What to buy follows the name and amount that result.
     */
    fun complete(line: String, given: IngredientParts): IngredientParts {
        val rules = split(line)
        val amount = withAmount(given, rules)
        val name = given.name?.trim()?.takeIf { it.isNotEmpty() } ?: rules.canonicalName.ifBlank { null }
        val preparation = given.preparation ?: rules.preparation
        return amount.copy(
            name = name,
            preparation = preparation,
            note = given.note ?: rules.note,
            optional = given.optional || rules.isOptional,
            toTaste = given.toTaste || rules.toTaste && given.quantity == null,
            alternatives = given.alternatives.ifEmpty { rules.alternatives },
            aisle = given.aisle ?: name?.let { aisleOf(it, amount.unit, preparation) },
            buy = given.buy ?: name?.let { BuyRules.of(it, amount.quantity, amount.quantityMax, amount.unit) },
        )
    }

    /** Counted parts written after the food: "3 garlic cloves" is 3 cloves of garlic, "2 celery stalks" 2 stalks of celery. */
    private val UNIT_AFTER = mapOf(" clove" to MeasureUnit.CLOVE, " stalk" to MeasureUnit.STALK, " sprig" to MeasureUnit.SPRIG)

    private fun unitAfter(canonical: String, unit: MeasureUnit?): Pair<String, MeasureUnit?> {
        if (unit != null) return canonical to unit
        val (end, counted) = UNIT_AFTER.entries.firstOrNull { canonical.endsWith(it.key) } ?: return canonical to null
        return canonical.dropLast(end.length).trim().takeIf { it.isNotEmpty() }?.let { it to counted } ?: (canonical to null)
    }

    /** The amount the source gave, with its unit only; else the line's own. */
    private fun withAmount(given: IngredientParts, rules: SplitIngredient): IngredientParts = if (given.quantity != null) {
        given
    } else {
        given.copy(quantity = rules.quantity, quantityMax = rules.quantityMax, unit = given.unit ?: rules.unit)
    }

    private fun aisleOf(name: String, unit: MeasureUnit?, preparation: String?): Aisle? = Aisles.guess(name, unit, preparation).takeIf { it != Aisle.OTHER }

    /** [text] as one amount the way recipes write them ("1/2", "1½", "1 1/2", "0,5"), or null when it's anything else. */
    fun amountOf(text: String): Double? = Amounts.value(LineText.clean(text))

    /** The unit [word] is, when all of it is a unit as recipes write them ("Tbsp.", "tablespoons", "colheres de sopa"). */
    fun unitOf(word: String): MeasureUnit? {
        val text = LineText.portugueseMeasures(LineText.clean(word))
        return UnitWords.read(text)?.takeIf { it.length == text.length }?.unit
    }

    // ---- Notes and alternatives

    private val OR_START = Regex("""^(?:or|ou)\s+""", RegexOption.IGNORE_CASE)

    /** What starts a remark in a line's tail: "preferably organic", "such as basmati", "de preferência orgânico". */
    private val NOTE_WORDS = listOf(
        "preferably", "ideally", "such as", "like", "e\\.g\\.", "i like", "i use", "i used", "i prefer", "we like", "we use", "any brand",
        "see notes?", "see recipe", "note:", "de preferência", "preferencialmente", "tipo", "por exemplo", "eu uso", "eu usei", "eu gosto",
        "usei", "uso", "ver nota", "veja a nota",
    )
    private val NOTE_START = Regex("""^(?:${NOTE_WORDS.joinToString("|")})(?![\p{L}])""", RegexOption.IGNORE_CASE)

    /** The same inside a name, with no comma before it: "rice such as basmati". */
    private val NOTE_IN_NAME = Regex(
        """\s+(?:preferably|ideally|such as|e\.g\.|de preferência|preferencialmente|tipo)(?![\p{L}])\s*.*$""",
        RegexOption.IGNORE_CASE,
    )

    /** In brackets: an amount the parser has read, "optional", another choice, or a remark. */
    private fun readParentheticals(line: String, notes: MutableList<String>, alternatives: MutableList<String>) {
        for (text in IngredientLineParser.parentheticals(line)) {
            val or = OR_START.find(text)
            when {
                LineNotes.OPTIONAL_WORDS.any { it.equals(text, ignoreCase = true) } -> Unit
                // "(or 200 g frozen)", "(or Greek yogurt)".
                or != null -> alternatives += text.substring(or.range.last + 1)
                IngredientLineParser.statesAmount(text) -> Unit
                LineText.TO_TASTE_NOTES.any { it.equals(text, ignoreCase = true) } -> Unit
                else -> notes += text
            }
        }
    }

    private fun cutNameNote(name: String): Pair<String, String?> {
        val m = NOTE_IN_NAME.find(name) ?: return name to null
        val kept = name.substring(0, m.range.first).trim()
        return if (kept.isEmpty()) name to null else kept to m.value.trim()
    }

    /**
     * The parser's preparation, one part per comma: a part that starts like a remark is a note, one that starts with
     * "or" another choice, and "to taste" is the line's flag, not how it's cut.
     */
    private fun sortPreparation(preparation: String?, notes: MutableList<String>, alternatives: MutableList<String>): String? {
        val kept = mutableListOf<String>()
        for (part in preparation.orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() }) {
            val or = OR_START.find(part)
            when {
                NOTE_START.containsMatchIn(part) -> notes += part
                or != null && kept.isEmpty() -> alternatives += part.substring(or.range.last + 1)
                LineText.TO_TASTE_NOTES.any { it.equals(part, ignoreCase = true) } || part.equals("more to taste", ignoreCase = true) -> Unit
                else -> kept += part
            }
        }
        return kept.joinToString(", ").ifBlank { null }
    }

    // ---- How sure

    private val DIGIT = Regex("""\d""")
    private val WORD_BREAK = Regex("""\s+""")
    private val JOINED = Regex("""\s(?:and|e|&|\+)\s""", RegexOption.IGNORE_CASE)
    private val MORE_CHOICES = Regex("""\s(?:or|ou)\s""", RegexOption.IGNORE_CASE)

    /** Measures the parser has no unit for: the amount was read, and the measure stayed in the name. */
    private val UNKNOWN_MEASURE = Regex(
        """^(?:colher(?:es)? de (?:sobremesa|café|cafe)|copos?|canecas?|conchas?|knobs?|thumbs?|glugs?|scoops?|squeezes?|shots?|inch(?:es)?)(?![\p{L}])""",
        RegexOption.IGNORE_CASE,
    )

    /** Two foods a line names as one, on purpose. */
    private val PAIRS = setOf("salt and pepper", "half and half", "mac and cheese", "macaroni and cheese", "sal e pimenta", "sal e pimenta-do-reino")

    private const val MIN_LETTERS = 2
    private const val LONG_NAME = 6
    private const val VERY_LONG_NAME = 9
    private const val SURE = 1.0
    private const val UNREADABLE = 0.2
    private const val MAJOR = 0.5
    private const val MINOR = 0.3

    @Suppress("CyclomaticComplexMethod") // One reason to doubt per line, read as a list.
    private fun confidence(line: String, parsed: ParsedIngredient, name: String, canonical: String): Double {
        val text = line.trim()
        if (name.count { it.isLetter() } < MIN_LETTERS || canonical.isBlank()) return if (text.isEmpty()) 0.0 else UNREADABLE
        var doubt = 0.0
        // "For the sauce:" is a heading, not a food.
        if (text.endsWith(":")) doubt += MAJOR
        // An amount the parser couldn't place is still in the name: "2 x", "1 2 cups".
        if (DIGIT.containsMatchIn(name)) doubt += MAJOR
        if (parsed.quantity != null && UNKNOWN_MEASURE.containsMatchIn(name)) doubt += MAJOR
        val words = name.split(WORD_BREAK).size
        if (words > VERY_LONG_NAME) doubt += MAJOR else if (words > LONG_NAME) doubt += MINOR
        if (JOINED.containsMatchIn(name) && name.lowercase() !in PAIRS && name.lowercase() !in LineText.SEASONINGS) doubt += MINOR
        if (MORE_CHOICES.containsMatchIn(name)) doubt += MINOR
        if (text.count { it == '(' } != text.count { it == ')' }) doubt += MINOR
        return (SURE - doubt).coerceIn(0.0, SURE)
    }
}
