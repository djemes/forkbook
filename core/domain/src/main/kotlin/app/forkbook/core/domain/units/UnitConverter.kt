package app.forkbook.core.domain.units

import app.forkbook.core.model.Dimension
import app.forkbook.core.model.MeasureUnit
import app.forkbook.core.model.UnitSystem
import kotlin.math.round

/** An amount ready to show: rounded, in the unit that reads best, and marked "≈" when converted through a density. */
data class DisplayAmount(
    val number: KitchenNumber,
    val numberMax: KitchenNumber?,
    val unit: MeasureUnit?,
    val approximate: Boolean,
    /** For counted items with a fraction: the weight, so "1½ eggs (≈ 75 g)" reads clearly (CK-7). */
    val gramsHint: Double? = null,
)

/**
 * Converts amounts for display (CK-8): volume↔volume and mass↔mass exactly; volume↔mass only with the
 * food's grams per ml, marked approximate. Stored data is never converted (planning/ARCHITECTURE.md §4).
 */
object UnitConverter {

    data class Converted(val value: Double, val unit: MeasureUnit, val approximate: Boolean)

    /**
     * @param gramsPerMl the food's density, when known (USDA portion or table)
     * @param isLiquid liquids stay volumes in metric; dry foods in cups become grams (≈) when the density is known
     */
    fun convert(value: Double, unit: MeasureUnit, system: UnitSystem, gramsPerMl: Double? = null, isLiquid: Boolean = false): Converted =
        when (system) {
            UnitSystem.AS_WRITTEN -> Converted(value, unit, false)
            UnitSystem.METRIC -> toMetric(value, unit, gramsPerMl, isLiquid)
            UnitSystem.US -> toUs(value, unit)
        }

    private fun toMetric(value: Double, unit: MeasureUnit, gramsPerMl: Double?, isLiquid: Boolean): Converted {
        val base = value * unit.factor
        return when {
            unit.dimension == Dimension.COUNT -> Converted(value, unit, false)
            unit.isMass -> Converted(base, MeasureUnit.GRAM, false).best(UnitSystem.METRIC)
            // Spoons are metric-friendly (5 ml, 15 ml) and stay as written.
            unit == MeasureUnit.TEASPOON || unit == MeasureUnit.TABLESPOON -> Converted(value, unit, false)
            !isLiquid && gramsPerMl != null -> Converted(base * gramsPerMl, MeasureUnit.GRAM, true).best(UnitSystem.METRIC)
            unit in METRIC_VOLUMES -> Converted(value, unit, false)
            else -> Converted(base, MeasureUnit.MILLILITER, false).best(UnitSystem.METRIC)
        }
    }

    private fun toUs(value: Double, unit: MeasureUnit): Converted {
        val base = value * unit.factor
        return when {
            unit.dimension == Dimension.COUNT -> Converted(value, unit, false)
            unit.isVolume && unit in US_VOLUMES -> Converted(value, unit, false)
            unit.isVolume -> Converted(base, MeasureUnit.MILLILITER, false).best(UnitSystem.US)
            unit in US_MASSES -> Converted(value, unit, false)
            // Grams become ounces and pounds, exactly. Weights never turn into cups: "500 g beef" isn't a volume.
            else -> Converted(base, MeasureUnit.GRAM, false).best(UnitSystem.US)
        }
    }

    private val METRIC_VOLUMES = setOf(MeasureUnit.MILLILITER, MeasureUnit.CENTILITER, MeasureUnit.DECILITER, MeasureUnit.LITER)
    private val US_VOLUMES = setOf(
        MeasureUnit.TEASPOON, MeasureUnit.TABLESPOON, MeasureUnit.FLUID_OUNCE, MeasureUnit.CUP, MeasureUnit.PINT,
        MeasureUnit.QUART, MeasureUnit.GALLON,
    )
    private val US_MASSES = setOf(MeasureUnit.OUNCE, MeasureUnit.POUND)

    /** Re-expresses a base amount (g or ml) in the unit a cook would use. */
    private fun Converted.best(system: UnitSystem): Converted {
        val base = value * unit.factor
        val target = if (unit.isMass) bestMass(base, system) else bestVolume(base, system)
        return Converted(base / target.factor, target, approximate)
    }

    private fun bestMass(grams: Double, system: UnitSystem): MeasureUnit = when (system) {
        UnitSystem.US -> if (grams >= MeasureUnit.POUND.factor) MeasureUnit.POUND else MeasureUnit.OUNCE
        else -> if (grams >= 1000) MeasureUnit.KILOGRAM else MeasureUnit.GRAM
    }

    private fun bestVolume(ml: Double, system: UnitSystem): MeasureUnit = when (system) {
        UnitSystem.US -> when {
            ml < MeasureUnit.TABLESPOON.factor - 0.01 -> MeasureUnit.TEASPOON
            ml < MeasureUnit.CUP.factor / 4 - 0.01 -> MeasureUnit.TABLESPOON
            ml <= MeasureUnit.CUP.factor * 8 -> MeasureUnit.CUP
            else -> MeasureUnit.QUART
        }
        else -> if (ml >= 1000) MeasureUnit.LITER else MeasureUnit.MILLILITER
    }
}

/** Kitchen-friendly rounding (CK-7, planning/ARCHITECTURE.md §4). */
object KitchenRounding {

    private val FINE = listOf(2, 3, 4, 8)
    private val COARSE = listOf(2, 3, 4)

    private val US_LARGE = setOf(
        MeasureUnit.CUP, MeasureUnit.FLUID_OUNCE, MeasureUnit.PINT, MeasureUnit.QUART, MeasureUnit.GALLON, MeasureUnit.OUNCE, MeasureUnit.POUND,
    )

    fun round(value: Double, unit: MeasureUnit?): KitchenNumber = when (unit) {
        MeasureUnit.GRAM, MeasureUnit.MILLILITER -> KitchenNumber.decimal(metric(value))
        MeasureUnit.KILOGRAM, MeasureUnit.LITER -> KitchenNumber.decimal(step(value, if (value < 10) 0.05 else 0.1))
        MeasureUnit.MILLIGRAM -> KitchenNumber.decimal(step(value, if (value < 10) 0.5 else 1.0))
        MeasureUnit.CENTILITER, MeasureUnit.DECILITER -> KitchenNumber.decimal(step(value, 0.5))
        MeasureUnit.TEASPOON, MeasureUnit.TABLESPOON -> KitchenNumber.fraction(value, if (value < 1) listOf(2, 4, 8) else listOf(2, 4))
        in US_LARGE -> KitchenNumber.fraction(value, if (value < 10) FINE else listOf(2))
        else -> count(value)
    }

    /** Counts and the rest: halves, thirds and quarters, whole numbers once there are many. */
    private fun count(value: Double): KitchenNumber = when {
        value >= 10 -> KitchenNumber.decimal(round(value))
        value >= 3 -> KitchenNumber.fraction(value, listOf(2))
        else -> KitchenNumber.fraction(value, COARSE)
    }

    /** Grams and ml: to 0.5 under 10, to 1 under 100, to 5 under 1,000, to 10 above. */
    private fun metric(v: Double): Double = when {
        v < 10 -> step(v, 0.5)
        v < 100 -> step(v, 1.0)
        v < 1000 -> step(v, 5.0)
        else -> step(v, 10.0)
    }

    private fun step(v: Double, by: Double): Double = round(v / by) * by
}
