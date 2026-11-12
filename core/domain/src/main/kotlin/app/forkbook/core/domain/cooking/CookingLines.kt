package app.forkbook.core.domain.cooking

import app.forkbook.core.domain.ingredient.IngredientLineParser
import app.forkbook.core.domain.ingredient.IngredientNames
import app.forkbook.core.domain.ingredient.IngredientSplitter
import app.forkbook.core.domain.ingredient.ParsedIngredient
import app.forkbook.core.domain.nutrition.Densities
import app.forkbook.core.domain.units.DisplayAmount
import app.forkbook.core.domain.units.Scaler
import app.forkbook.core.model.Dimension
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.MeasureUnit
import app.forkbook.core.model.UnitSystem

/**
 * An ingredient line in cooking mode (CK-7, CK-8). [amount] is set when servings or units change what the line says;
 * otherwise [writtenAmount] is the amount as the recipe gives it, so the screen can stress it either way.
 */
data class CookingLine(
    val amount: DisplayAmount?,
    /** A counted unit in the recipe's own word ("cloves"). Null for grams, cups and the like, which the app names. */
    val unitWord: String?,
    val writtenAmount: String?,
    /** What follows the amount. */
    val rest: String,
    /** The line exactly as written, always one tap away. */
    val original: String,
    /** The line in its parts, for the recipe page (Phase 8.17); null when they'd leave out something the line says. */
    val parts: LineParts? = null,
) {
    val changed: Boolean get() = amount != null
}

/**
 * What follows the amount on the recipe page, in parts (Phase 8.17): the food as written, then how it's cut, a remark,
 * other choices and the flags. Nothing here is converted or reworded.
 */
data class LineParts(
    /** The food as written, with its size word ("large eggs"); agrees with a scaled count. */
    val name: String,
    val preparation: String? = null,
    val note: String? = null,
    val alternatives: List<String> = emptyList(),
    val optional: Boolean = false,
    val toTaste: Boolean = false,
    /** The amount and unit as written ("2 tbsp" of "2 tbsp chopped parsley"), without the words a part holds. */
    val writtenAmount: String? = null,
)

/** Works out a line for display. The stored line is never changed (CLAUDE.md rule 13). */
object CookingLines {

    private val METRIC_UNITS = setOf(
        MeasureUnit.GRAM, MeasureUnit.KILOGRAM, MeasureUnit.MILLIGRAM, MeasureUnit.MILLILITER, MeasureUnit.CENTILITER,
        MeasureUnit.DECILITER, MeasureUnit.LITER, MeasureUnit.TEASPOON, MeasureUnit.TABLESPOON,
    )
    private val US_UNITS = setOf(
        MeasureUnit.OUNCE, MeasureUnit.POUND, MeasureUnit.TEASPOON, MeasureUnit.TABLESPOON, MeasureUnit.FLUID_OUNCE, MeasureUnit.CUP,
        MeasureUnit.PINT, MeasureUnit.QUART, MeasureUnit.GALLON,
    )

    /**
     * The line at [factor] in [system]. A line with its parts (format 2) is scaled from them: both ends of a range, never
     * "to taste", and a line with no amount stays as written. [withParts] also works out [CookingLine.parts], which
     * only the recipe page shows.
     */
    fun line(ingredient: Ingredient, factor: Double, system: UnitSystem, withParts: Boolean = false): CookingLine {
        val text = ingredient.originalText
        val written = IngredientLineParser.parse(text)
        val p = amountOf(ingredient, written)
        val start = nameStart(text, written)
        val writtenAmount = if (start > 0) text.substring(0, start).trim().takeIf { it.isNotEmpty() } else null
        val rest = if (start >= 0) text.substring(start) else text
        val amount = Scaler.scale(p, factor, system, gramsPerMl(ingredient, p), gramsPerItem(ingredient, p), Densities.gramsPerMl(p.name) != null)
        val asWritten = amount == null || start < 0 || keepsWritten(p, written, factor, system)
        val count = amount?.let { it.numberMax?.value ?: it.number.value }
        val parts = if (withParts) parts(ingredient, writtenAmount, rest, written, count.takeIf { !asWritten && p.unit == null }) else null
        if (asWritten || count == null) return CookingLine(null, null, writtenAmount, rest, text, parts)
        // The recipe's own word for a counted unit, when the amount is still in it; else the app names the unit.
        val unitWord = p.unitRaw?.takeIf { p.unit?.dimension == Dimension.COUNT && p.unit == written.unit }?.let { IngredientNames.agree(it, count) }
        val named = if (p.unit == null) agreeName(rest, written, count) else rest
        return CookingLine(amount, unitWord, null, named, text, parts)
    }

    /** The amount to scale: the line's parts when it has them, else what the words say. */
    private fun amountOf(ingredient: Ingredient, written: ParsedIngredient): ParsedIngredient = when {
        !ingredient.hasParts -> written
        // "To taste" has nothing to scale, whatever number came with it.
        ingredient.toTaste -> written.copy(quantity = null, quantityMax = null)
        else -> written.copy(
            quantity = ingredient.quantity,
            quantityMax = ingredient.quantityMax,
            unit = ingredient.unit?.let { u -> MeasureUnit.entries.firstOrNull { it.name == u } },
        )
    }

    /** Same servings, and already in units of this system: the recipe's own words read best, unless its parts say otherwise. */
    private fun keepsWritten(p: ParsedIngredient, written: ParsedIngredient, factor: Double, system: UnitSystem): Boolean {
        if (factor != 1.0) return false
        if (p.quantity != written.quantity || p.quantityMax != written.quantityMax || p.unit != written.unit) return false
        val unit = p.unit
        return when {
            system == UnitSystem.AS_WRITTEN || unit == null || unit.dimension == Dimension.COUNT -> true
            system == UnitSystem.METRIC -> unit in METRIC_UNITS
            else -> unit in US_UNITS
        }
    }

    // ---- The page's parts

    /** Words a line's flags and joins are written with, which no part needs to hold. */
    private val FLAG_WORDS = setOf(
        "optional", "opcional", "or", "ou", "to", "taste", "a", "gosto", "and", "e", "of", "de", "do", "da", "the", "for", "para",
        "if", "se", "needed", "desired", "necessário", "more", "mais", "plus", "extra",
    )
    private val WORD = Regex("""[\p{L}\p{N}]+""")

    /**
     * [rest], the line after its amount, in parts. The food's words are the line's own; the rest comes from the line's
     * parts, or from the rules when it has none. Null when the rules aren't sure of the line or a word of it would go
     * missing: then the page shows the line as written.
     */
    private fun parts(ingredient: Ingredient, lead: String?, rest: String, written: ParsedIngredient, count: Double?): LineParts? {
        val split = IngredientSplitter.split(ingredient.originalText)
        if (split.ambiguous || split.name.isBlank()) return null
        // "2 tbsp chopped parsley": the words before the food that aren't the amount ("chopped") belong to a part.
        val amountEnd = lead?.let { amountEnd(it, written.unitRaw) } ?: 0
        val amount = lead?.substring(0, amountEnd)?.trim()?.ifEmpty { null }
        val between = lead?.substring(amountEnd).orEmpty()
        val sizeAt = written.size?.let { rest.indexOf(it, ignoreCase = true) } ?: -1
        val nameAt = rest.indexOf(split.name, ignoreCase = true)
        val size = written.size?.takeIf { sizeAt in 0 until nameAt }?.let { rest.substring(sizeAt, sizeAt + it.length) }
        val food = count?.let { IngredientNames.agree(split.name, it) } ?: split.name
        val parts = if (ingredient.hasParts) {
            LineParts(
                listOfNotNull(size, food).joinToString(" "),
                ingredient.preparation,
                ingredient.note,
                ingredient.alternatives,
                ingredient.isOptional,
                ingredient.toTaste,
                amount,
            )
        } else {
            LineParts(listOfNotNull(size, food).joinToString(" "), split.preparation, split.note, split.alternatives, split.isOptional, split.toTaste, amount)
        }
        return parts.takeIf { holdsEveryWord("$between $rest", it, split.name) }
    }

    private val LEADING_AMOUNT = Regex("""^[\d\s½⅓⅔¼¾⅕⅖⅗⅘⅙⅚⅛⅜⅝⅞./,–—-]+""")

    /** Where the amount and unit end in the words before the food: after the unit as written, else after the number. */
    private fun amountEnd(lead: String, unitRaw: String?): Int {
        val number = LEADING_AMOUNT.find(lead)?.value?.trimEnd()?.length ?: 0
        val unit = unitRaw?.let { lead.indexOf(it, startIndex = number, ignoreCase = true) }?.takeIf { it >= 0 }
        return if (unit != null) unit + unitRaw.length else number
    }

    private fun holdsEveryWord(rest: String, parts: LineParts, writtenName: String): Boolean {
        val held = words(listOfNotNull(parts.name, writtenName, parts.preparation, parts.note).joinToString(" ") + " " + parts.alternatives.joinToString(" "))
        return words(rest).all { it in held || it in FLAG_WORDS }
    }

    private fun words(text: String): Set<String> = WORD.findAll(text.lowercase()).map { it.value }.toSet()

    // ---- Amounts

    /** Where the food starts in the line: its size word when it has one ("large eggs"). */
    private fun nameStart(text: String, p: ParsedIngredient): Int {
        val name = text.indexOf(p.name, ignoreCase = true)
        val size = p.size?.let { text.indexOf(it, ignoreCase = true) } ?: -1
        return if (size in 0 until name) size else name
    }

    private fun agreeName(rest: String, p: ParsedIngredient, count: Double): String {
        val at = rest.indexOf(p.name, ignoreCase = true)
        if (at < 0) return rest
        return rest.substring(0, at) + IngredientNames.agree(rest.substring(at, at + p.name.length), count) + rest.substring(at + p.name.length)
    }

    /** The line's own weight says more than any table: what was stated, chosen or worked out for this food. */
    private fun gramsPerMl(ingredient: Ingredient, p: ParsedIngredient): Double? {
        val grams = ingredient.grams ?: p.statedGrams ?: return null
        val quantity = p.countedQuantity ?: return null
        val unit = p.unit?.takeIf { it.isVolume } ?: return null
        return grams / (quantity * unit.factor)
    }

    private fun gramsPerItem(ingredient: Ingredient, p: ParsedIngredient): Double? {
        val grams = ingredient.grams ?: return null
        val quantity = p.countedQuantity ?: return null
        return grams / quantity
    }
}
