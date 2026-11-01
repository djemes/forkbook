package app.forkbook.core.domain.cooking

import app.forkbook.core.domain.ingredient.IngredientLineParser
import app.forkbook.core.domain.ingredient.IngredientNames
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
) {
    val changed: Boolean get() = amount != null
}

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

    fun line(ingredient: Ingredient, factor: Double, system: UnitSystem): CookingLine {
        val text = ingredient.originalText
        val p = IngredientLineParser.parse(text)
        val start = nameStart(text, p)
        val written = if (start > 0) text.substring(0, start).trim().takeIf { it.isNotEmpty() } else null
        val rest = if (start >= 0) text.substring(start) else text
        val amount = Scaler.scale(p, factor, system, gramsPerMl(ingredient, p), gramsPerItem(ingredient, p), Densities.gramsPerMl(p.name) != null)
        if (amount == null || start < 0 || keepsWritten(p, factor, system)) return CookingLine(null, null, written, rest, text)
        val count = amount.numberMax?.value ?: amount.number.value
        val unitWord = p.unitRaw?.takeIf { p.unit?.dimension == Dimension.COUNT }?.let { IngredientNames.agree(it, count) }
        val named = if (p.unit == null) agreeName(rest, p, count) else rest
        return CookingLine(amount, unitWord, null, named, text)
    }

    /** Same servings, and already in units of this system: the recipe's own words read best. */
    private fun keepsWritten(p: ParsedIngredient, factor: Double, system: UnitSystem): Boolean {
        if (factor != 1.0) return false
        val unit = p.unit
        return when {
            system == UnitSystem.AS_WRITTEN || unit == null || unit.dimension == Dimension.COUNT -> true
            system == UnitSystem.METRIC -> unit in METRIC_UNITS
            else -> unit in US_UNITS
        }
    }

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
