package app.forkbook.core.domain.units

import app.forkbook.core.domain.ingredient.ParsedIngredient
import app.forkbook.core.model.Dimension
import app.forkbook.core.model.MeasureUnit
import app.forkbook.core.model.UnitSystem

/**
 * Scales an ingredient for a different number of servings and shows it in the chosen units (CK-7, CK-8):
 * quantity × factor, converted, then rounded the kitchen way. Counted items keep fractions and gain their
 * weight when it isn't a whole number ("1½ eggs (≈ 75 g)").
 */
object Scaler {

    /**
     * @param gramsPerItem a counted item's weight (from the USDA portion), for the "≈ 75 g" hint
     * @param gramsPerMl the food's density, for metric cups → grams
     */
    fun scale(
        p: ParsedIngredient,
        factor: Double,
        system: UnitSystem,
        gramsPerMl: Double? = null,
        gramsPerItem: Double? = null,
        isLiquid: Boolean = false,
    ): DisplayAmount? {
        val qty = p.quantity ?: return null
        val unit = p.unit
        if (unit == null || unit.dimension == Dimension.COUNT) {
            val low = qty * factor
            val high = p.quantityMax?.times(factor)
            val number = KitchenRounding.round(low, unit)
            val hint = if (number.isFraction && gramsPerItem != null && unit == null) low * gramsPerItem else null
            return DisplayAmount(number, high?.let { KitchenRounding.round(it, unit) }, unit, approximate = false, gramsHint = hint)
        }
        val low = UnitConverter.convert(qty * factor, unit, system, gramsPerMl, isLiquid)
        // The high end of a range goes into the low end's unit, so "2–3 cups" doesn't become "2 cups–1 quart".
        val high = p.quantityMax?.let { max ->
            val c = UnitConverter.convert(max * factor, unit, system, gramsPerMl, isLiquid)
            c.value * c.unit.factor / low.unit.factor
        }
        return DisplayAmount(
            number = KitchenRounding.round(low.value, low.unit),
            numberMax = high?.let { KitchenRounding.round(it, low.unit) },
            unit = low.unit,
            approximate = low.approximate,
        )
    }

    /** The scale factor for showing [target] servings of a recipe written for [written]. */
    fun factor(written: Double, target: Double): Double = if (written > 0 && target > 0) target / written else 1.0
}
