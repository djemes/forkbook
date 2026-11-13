package app.forkbook.core.domain.shopping

import app.forkbook.core.domain.ingredient.BuyRules
import app.forkbook.core.domain.units.KitchenNumber
import app.forkbook.core.domain.units.KitchenRounding
import app.forkbook.core.model.Dimension
import app.forkbook.core.model.MeasureUnit
import app.forkbook.core.model.UnitSystem
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * One piece of a row's total: "½ cup", "12 cloves", "3–4". [unit] null is a plain count. [need]: a count was rounded up
 * to what can be bought, and this is what the recipes use ("2 (you need 1½)").
 */
data class AmountPiece(
    val number: KitchenNumber,
    val numberMax: KitchenNumber? = null,
    val unit: MeasureUnit? = null,
    val need: KitchenNumber? = null,
)

/** A row's total: pieces side by side when they can't be added up ("12 cloves + 1 tbsp"), and how it's bought. */
data class RowAmount(val pieces: List<AmountPiece> = emptyList(), val hint: AmountPiece? = null)

/** One contribution's amount at the servings it was added at. [use]: the fruit's juice or zest, else null. */
data class Measure(val quantity: Double, val quantityMax: Double? = null, val unit: MeasureUnit? = null, val use: BuyRules.Use? = null)

/**
 * Adds a row's amounts up (Phase 8.17, SHOP-2). Units convert only within a dimension; across dimensions only through
 * [ShoppingTables]. Counts round up to what can be bought and say what's needed; measures keep exact totals, in the
 * units a cook would use in [system]: "½ cup + 1 tbsp", not "9 tbsp". Pure, no Android.
 */
object ShoppingAmounts {

    private const val EPS = 1e-6
    private const val TBSP_PER_CUP = 16.0
    private const val TBSP_PER_QUARTER = 4.0
    private const val TSP_PER_TBSP = 3.0
    private const val OZ_PER_LB = 16.0
    private const val HINT_FROM = 4.0
    private const val LARGE_CUPS = 4.0

    private val SMALL_COUNTS = setOf(MeasureUnit.PINCH, MeasureUnit.DASH, MeasureUnit.DROP)
    private val METRIC_UNITS = setOf(
        MeasureUnit.GRAM, MeasureUnit.KILOGRAM, MeasureUnit.MILLIGRAM, MeasureUnit.MILLILITER, MeasureUnit.CENTILITER,
        MeasureUnit.DECILITER, MeasureUnit.LITER,
    )
    private val SPOONS = setOf(MeasureUnit.TEASPOON, MeasureUnit.TABLESPOON)

    /** A sum with both ends of its ranges. */
    private data class Sum(val min: Double, val max: Double) {
        operator fun plus(m: Measure) = Sum(min + m.quantity, max + (m.quantityMax ?: m.quantity))
    }

    fun total(key: String, measures: List<Measure>, system: UnitSystem): RowAmount {
        val counted = crossed(key, measures)
        val pieces = mutableListOf<AmountPiece>()
        val groups = counted.groupBy { bucket(it.unit) }
        groups.forEach { (bucket, group) ->
            when (bucket) {
                Dimension.MASS -> pieces += mass(group, resolve(system, group))
                Dimension.VOLUME -> pieces += volume(group, resolve(system, group))
                else -> group.groupBy { it.unit }.forEach { (unit, same) -> pieces += count(same, unit) }
            }
        }
        return RowAmount(pieces, hint(key, counted, system))
    }

    /** Dimension, with counts by unit so cloves and cans stay apart. */
    private fun bucket(unit: MeasureUnit?): Dimension = unit?.dimension ?: Dimension.COUNT

    /** Volumes of a food the table counts, when the row already counts it that way: minced garlic joins the cloves. */
    private fun crossed(key: String, measures: List<Measure>): List<Measure> {
        val cross = ShoppingTables.cross(key) ?: return measures
        if (measures.none { it.unit == cross.unit }) return measures
        return measures.map { m ->
            val unit = m.unit
            if (unit != null && unit.isVolume) {
                Measure(m.quantity * unit.factor * cross.countPerMl, m.quantityMax?.let { it * unit.factor * cross.countPerMl }, cross.unit, m.use)
            } else {
                m
            }
        }
    }

    /** "As written" totals in the system the lines use: metric when every unit is, US when none is. */
    private fun resolve(system: UnitSystem, group: List<Measure>): UnitSystem {
        if (system != UnitSystem.AS_WRITTEN) return system
        val units = group.mapNotNull { it.unit }.filterNot { it in SPOONS }
        return when {
            units.isEmpty() -> UnitSystem.US
            units.all { it in METRIC_UNITS } -> UnitSystem.METRIC
            units.none { it in METRIC_UNITS } -> UnitSystem.US
            else -> UnitSystem.METRIC
        }
    }

    /**
     * A count. A fruit's juice and zest come from the same fruit, so they buy for the larger of the two; whole fruit
     * adds to that. Rounded up to what can be bought; a range shows as written when both ends are whole.
     */
    private fun count(group: List<Measure>, unit: MeasureUnit?): AmountPiece {
        val whole = group.filter { it.use == null }.fold(Sum(0.0, 0.0)) { s, m -> s + m }
        val juice = group.filter { it.use == BuyRules.Use.JUICE || it.use == BuyRules.Use.BOTH }.fold(Sum(0.0, 0.0)) { s, m -> s + m }
        val zest = group.filter { it.use == BuyRules.Use.ZEST || it.use == BuyRules.Use.BOTH }.fold(Sum(0.0, 0.0)) { s, m -> s + m }
        val sum = Sum(whole.min + max(juice.min, zest.min), whole.max + max(juice.max, zest.max))
        if (unit in SMALL_COUNTS) return AmountPiece(KitchenRounding.round(sum.max, unit), unit = unit)
        val isRange = sum.max > sum.min + EPS
        return when {
            isRange && isWhole(sum.min) && isWhole(sum.max) -> AmountPiece(whole(sum.min), whole(sum.max), unit)
            else -> {
                val buy = ceil(sum.max - EPS)
                AmountPiece(whole(buy), unit = unit, need = if (buy - sum.max > EPS) KitchenRounding.round(sum.max, null) else null)
            }
        }
    }

    private fun mass(group: List<Measure>, system: UnitSystem): AmountPiece {
        val g = group.fold(Sum(0.0, 0.0)) { s, m -> s + m.inBase() }
        val unit = when (system) {
            UnitSystem.US -> if (g.max >= MeasureUnit.POUND.factor - EPS) MeasureUnit.POUND else MeasureUnit.OUNCE
            else -> if (g.max >= MeasureUnit.KILOGRAM.factor - EPS) MeasureUnit.KILOGRAM else MeasureUnit.GRAM
        }
        return single(g, unit)
    }

    private fun volume(group: List<Measure>, system: UnitSystem): List<AmountPiece> {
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

    /** How it's bought, when the table knows: "about 2 heads" for 15 cloves, "about 1½ sticks" of butter in US units. */
    private fun hint(key: String, measures: List<Measure>, system: UnitSystem): AmountPiece? = ShoppingTables.hints(key).firstNotNullOfOrNull { hint ->
        if (hint.system != null && hint.system != system) return@firstNotNullOfOrNull null
        val total = when (hint.from) {
            MeasureUnit.MILLILITER -> measures.filter { it.unit?.isVolume == true }.sumOf { it.inBase().let { b -> b.quantityMax ?: b.quantity } }
            MeasureUnit.GRAM -> measures.filter { it.unit?.isMass == true }.sumOf { it.inBase().let { b -> b.quantityMax ?: b.quantity } }
            else -> measures.filter { it.unit == hint.from }.sumOf { it.quantityMax ?: it.quantity }
        }
        val each = total / hint.each
        when {
            total <= EPS -> null
            hint.from == MeasureUnit.CLOVE && total < HINT_FROM -> null
            hint.to == MeasureUnit.STICK -> AmountPiece(KitchenNumber.fraction(ceil(each * 2 - EPS) / 2, listOf(2)), unit = hint.to)
            else -> AmountPiece(whole(ceil(each - EPS)), unit = hint.to)
        }
    }

    /** In grams or millilitres. */
    private fun Measure.inBase(): Measure {
        val factor = unit?.factor ?: 1.0
        return Measure(quantity * factor, quantityMax?.let { it * factor }, unit, use)
    }

    private fun isWhole(v: Double) = kotlin.math.abs(v - v.roundToInt()) < EPS

    private fun whole(v: Double) = KitchenNumber.decimal(v.roundToInt().toDouble())
}
