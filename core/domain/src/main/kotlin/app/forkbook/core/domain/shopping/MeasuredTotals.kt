package app.forkbook.core.domain.shopping

import app.forkbook.core.domain.units.KitchenNumber
import app.forkbook.core.domain.units.KitchenRounding
import app.forkbook.core.model.MeasureUnit
import app.forkbook.core.model.UnitSystem
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * A row's weights and volumes added up (Phase 8.17), in the units a cook would use in a unit system: grams to
 * kilograms, ounces to pounds, and volumes as spoons and cups ("½ cup + 1 tbsp") or millilitres. Measures keep their
 * exact totals; only counts round up ([ShoppingAmounts]).
 */
internal object MeasuredTotals {

    private const val EPS = 1e-6
    private const val TBSP_PER_CUP = 16.0
    private const val TBSP_PER_QUARTER = 4.0
    private const val TSP_PER_TBSP = 3.0
    private const val LARGE_CUPS = 4.0

    val SPOONS = setOf(MeasureUnit.TEASPOON, MeasureUnit.TABLESPOON)

    fun mass(group: List<Measure>, system: UnitSystem): AmountPiece {
        val g = group.fold(Sum(0.0, 0.0)) { s, m -> s + m.inBase() }
        val unit = when (system) {
            UnitSystem.US -> if (g.max >= MeasureUnit.POUND.factor - EPS) MeasureUnit.POUND else MeasureUnit.OUNCE
            else -> if (g.max >= MeasureUnit.KILOGRAM.factor - EPS) MeasureUnit.KILOGRAM else MeasureUnit.GRAM
        }
        return single(g, unit)
    }

    fun volume(group: List<Measure>, system: UnitSystem): List<AmountPiece> {
        val ml = group.fold(Sum(0.0, 0.0)) { s, m -> s + m.inBase() }
        val spoonsOnly = group.all { it.unit in SPOONS }
        return when {
            ml.max > ml.min + EPS -> listOf(single(ml, bestVolume(ml.max, system, spoonsOnly)))
            system == UnitSystem.US -> spoonsAndCups(ml.max, cups = true)
            // Spoons are metric-friendly, as on the recipe page: "6 tbsp", not "89 ml".
            spoonsOnly -> spoonsAndCups(ml.max, cups = false)
            ml.max >= MeasureUnit.LITER.factor - EPS -> listOf(single(ml, MeasureUnit.LITER))
            else -> listOf(single(ml, MeasureUnit.MILLILITER))
        }
    }

    private fun bestVolume(ml: Double, system: UnitSystem, spoonsOnly: Boolean): MeasureUnit {
        val tbsp = ml / MeasureUnit.TABLESPOON.factor
        return when {
            system == UnitSystem.US || spoonsOnly -> when {
                tbsp < 1 - EPS -> MeasureUnit.TEASPOON
                tbsp < TBSP_PER_QUARTER - EPS || spoonsOnly && system != UnitSystem.US -> MeasureUnit.TABLESPOON
                else -> MeasureUnit.CUP
            }
            ml >= MeasureUnit.LITER.factor - EPS -> MeasureUnit.LITER
            else -> MeasureUnit.MILLILITER
        }
    }

    /**
     * A volume as a cook measures it: under a quarter cup (or without [cups]) in tablespoons and teaspoons ("1 tbsp +
     * 1½ tsp"); up to four cups in quarter or third cups and whole tablespoons ("½ cup + 1 tbsp"); more in cups.
     */
    @Suppress("ReturnCount") // One return per size of amount.
    private fun spoonsAndCups(ml: Double, cups: Boolean): List<AmountPiece> {
        val tbsp = ml / MeasureUnit.TABLESPOON.factor
        if (tbsp < TBSP_PER_QUARTER - EPS || !cups) {
            var whole = floor(tbsp + EPS)
            var tsp = KitchenRounding.round((tbsp - whole) * TSP_PER_TBSP, MeasureUnit.TEASPOON)
            if (tsp.value >= TSP_PER_TBSP - EPS) {
                whole += 1
                tsp = KitchenNumber.decimal(0.0)
            }
            return listOfNotNull(
                whole.takeIf { it > 0 }?.let { AmountPiece(whole(it), unit = MeasureUnit.TABLESPOON) },
                tsp.takeIf { it.value > EPS }?.let { AmountPiece(it, unit = MeasureUnit.TEASPOON) },
            ).ifEmpty { listOf(AmountPiece(KitchenRounding.round(tbsp * TSP_PER_TBSP, MeasureUnit.TEASPOON), unit = MeasureUnit.TEASPOON)) }
        }
        val cups = tbsp / TBSP_PER_CUP
        if (cups >= LARGE_CUPS - EPS) return listOf(AmountPiece(KitchenRounding.round(cups, MeasureUnit.CUP), unit = MeasureUnit.CUP))
        val quarters = floor(tbsp / TBSP_PER_QUARTER + EPS) * TBSP_PER_QUARTER
        val thirds = floor(tbsp / (TBSP_PER_CUP / 3) + EPS) * (TBSP_PER_CUP / 3)
        // Thirds only when they come out even: "⅓ cup", not "⅓ cup + 1 tbsp" for 6 tablespoons.
        val (inCups, denominator) = if ((tbsp - thirds).roundToInt() == 0 && (tbsp - quarters).roundToInt() != 0) thirds to 3 else quarters to 4
        val rest = (tbsp - inCups).roundToInt()
        return listOfNotNull(
            AmountPiece(KitchenNumber.fraction(inCups / TBSP_PER_CUP, listOf(denominator)), unit = MeasureUnit.CUP),
            rest.takeIf { it > 0 }?.let { AmountPiece(whole(it.toDouble()), unit = MeasureUnit.TABLESPOON) },
        )
    }

    private fun single(sum: Sum, unit: MeasureUnit): AmountPiece {
        val min = KitchenRounding.round(sum.min / unit.factor, unit)
        val max = KitchenRounding.round(sum.max / unit.factor, unit)
        return if (max.value > min.value + EPS) AmountPiece(min, max, unit) else AmountPiece(max, unit = unit)
    }
}
