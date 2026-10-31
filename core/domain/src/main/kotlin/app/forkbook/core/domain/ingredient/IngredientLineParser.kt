package app.forkbook.core.domain.ingredient

import app.forkbook.core.model.MeasureUnit

/**
 * What an ingredient line says, read by rules with no AI (NUT-3, R3). The original text is always kept by
 * the caller; this is derived from it and can be recomputed at any time.
 */
data class ParsedIngredient(
    /** The amount, or the low end of a range. Null when the line has none ("salt, to taste"). */
    val quantity: Double?,
    /** The high end of a range ("2–3 cloves"). */
    val quantityMax: Double?,
    val unit: MeasureUnit?,
    /** The unit as written ("Tbsp."). */
    val unitRaw: String?,
    /** "large", "medium", "small" when written; picks the USDA portion for counted items. */
    val size: String?,
    /** The food, without amount, size or preparation ("all-purpose flour"). */
    val name: String,
    /** "finely chopped", "sifted"… */
    val preparation: String?,
    val isOptional: Boolean,
    /** Left out of nutrition on purpose: "to taste", a pinch, oil for frying, optional (NUT-4). */
    val notCounted: Boolean,
    /** Total weight the line states besides its main amount: "2 cups (250 g)", "2 (14 oz) cans", "2 × 400 g". */
    val statedGrams: Double? = null,
    /** Total volume a parenthetical states for containers: "1 can (400 ml)". */
    val statedMl: Double? = null,
    /** What follows "or" ("milk or cream" → "cream"). Only the first choice is counted. */
    val alternative: String? = null,
) {
    /** The amount nutrition uses: the middle of a range, else the quantity. */
    val countedQuantity: Double? get() = quantity?.let { low -> quantityMax?.let { (low + it) / 2 } ?: low }
}

/**
 * Parses one ingredient line ("2 cups (250 g) all-purpose flour, sifted"). Handles Unicode and ASCII
 * fractions, mixed numbers, ranges, "x" counts, metric and US units, "1 (14 oz) can", "juice of 1 lemon",
 * "to taste" and "a pinch", parentheticals, and "or" alternatives (planning/ARCHITECTURE.md §4).
 */
object IngredientLineParser {

    private val PAREN = Regex("""[(\[]([^()\[\]]*)[)\]]""")
    private val JUICE_OF = Regex("""^(juice|zest|zest and juice|juice and zest)\s+(?:of\s+)""", RegexOption.IGNORE_CASE)
    private val OPTIONAL_PREFIX = Regex("""^optional\s*[:\-–]\s*""", RegexOption.IGNORE_CASE)
    private val VAGUE = Regex("""^(?:a bit of|a little bit of|a little|a touch of|some)(?![\p{L}])\s*""", RegexOption.IGNORE_CASE)
    private val OR_PREFIX = Regex("""^or\b""", RegexOption.IGNORE_CASE)
    private val EACH = Regex("""\beach\b""", RegexOption.IGNORE_CASE)

    /** The line with leading "optional:", "a bit of" and "juice of" taken off, and what they said. */
    private data class Prefixes(val cleaned: String, val rest: String, val optional: Boolean, val vague: Boolean, val juiceWord: String?)

    fun parse(line: String): ParsedIngredient {
        val pre = prefixes(line)
        val parenMatches = PAREN.findAll(pre.cleaned).toList()
        val lead = LeadReader.read(pre.rest)
        val name = if (pre.juiceWord != null) "${lead.rest} ${pre.juiceWord.lowercase()}" else lead.rest
        val notes = LineNotes.read(name)
        val optional = pre.optional || notes.optional || parenMatches.any { it.groupValues[1].trim().equals("optional", ignoreCase = true) }
        val (core, alternative) = LineNotes.splitAlternative(notes.name)
        val (food, prepParts) = LineNotes.splitPreparation(core)

        val hints = parenMatches.mapNotNull { m -> measureHint(m.groupValues[1])?.let { Hint(it, perItem = isPerItem(pre.cleaned, m)) } }
        val (grams, ml) = statedAmounts(lead, hints)
        val hasAmount = lead.quantity != null || grams != null
        val noAmountMeansSkip = pre.vague || notes.noAmountNote || food.lowercase() in LineText.SEASONINGS
        val notCounted = optional || notes.neverCounted || lead.unit in LeadReader.UNCOUNTED_UNITS || !hasAmount && noAmountMeansSkip

        return ParsedIngredient(
            quantity = lead.quantity,
            quantityMax = lead.quantityMax,
            unit = lead.unit,
            unitRaw = lead.unitRaw,
            size = lead.size,
            name = food.ifBlank { pre.cleaned },
            preparation = (prepParts + notes.prep).filter { it.isNotBlank() }.joinToString(", ").ifBlank { null },
            isOptional = optional,
            notCounted = notCounted,
            statedGrams = grams,
            statedMl = ml,
            alternative = alternative,
        )
    }

    private fun prefixes(line: String): Prefixes {
        var cleaned = LineText.clean(line)
        val optional = OPTIONAL_PREFIX.find(cleaned)?.also { cleaned = cleaned.substring(it.range.last + 1).trim() } != null
        var rest = LineText.tidy(PAREN.replace(cleaned, " "))
        val vague = VAGUE.find(rest)?.also { rest = rest.substring(it.range.last + 1).trim() } != null
        // "Juice of 1 lemon": the amount sits after the food word.
        val juice = JUICE_OF.find(rest)?.also { rest = rest.substring(it.range.last + 1) }
        return Prefixes(cleaned, rest, optional, vague, juice?.groupValues?.get(1))
    }

    // ---- Parentheticals and stated totals

    /** A mass or volume somewhere inside parentheses: "250 g", "about 2 lb", "14.5-ounce", "1 stick; 113g". */
    private fun measureHint(text: String): Measure? {
        val body = text.trim()
        // "(or 200 g frozen)" is another choice, not this line's weight.
        if (OR_PREFIX.containsMatchIn(body)) return null
        var i = 0
        while (i < body.length) {
            if (body[i].isDigit() || body[i] in "½⅓⅔¼¾⅛") {
                LeadReader.readMeasure(body.substring(i))?.let { return it.first }
                while (i < body.length && !body[i].isWhitespace()) i++
            }
            i++
        }
        return null
    }

    private data class Hint(val measure: Measure, val perItem: Boolean)

    /**
     * A parenthetical before the food's name is the size of each item ("2 (14 oz) cans", "1 can (400 ml)");
     * after it, the whole amount ("4 potatoes (about 3 pounds)"). "each" always means per item.
     */
    private fun isPerItem(cleaned: String, m: MatchResult): Boolean {
        if (EACH.containsMatchIn(m.groupValues[1])) return true
        val before = LineText.tidy(PAREN.replace(cleaned.substring(0, m.range.first), " "))
        if (before.isBlank()) return false
        return LeadReader.read(before).rest.isBlank()
    }

    /** (total grams, total ml) stated besides the main amount, scaled by the count for containers. */
    private fun statedAmounts(lead: Lead, hints: List<Hint>): Pair<Double?, Double?> {
        val container = UnitWords.isContainer(lead.unit)
        val count = if (container) lead.quantity?.let { low -> lead.quantityMax?.let { (low + it) / 2 } ?: low } ?: 1.0 else 1.0
        val all = listOfNotNull(lead.packageMeasure?.let { Hint(it, perItem = true) }) + hints
        fun total(h: Hint) = if (h.perItem) h.measure.base * count else h.measure.base
        val mass = all.firstOrNull { it.measure.unit.isMass }
        val volume = all.firstOrNull { it.measure.unit.isVolume }
        // A line already in grams keeps its own amount; for cups and spoons the stated weight wins (it's exact).
        val grams = if (lead.unit?.isMass == true) null else mass?.let(::total)
        val ml = if (container && volume != null) total(volume) else null
        return grams to ml
    }
}
