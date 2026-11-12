package app.forkbook.ui.format

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import app.forkbook.R
import app.forkbook.core.model.MeasureUnit

private val MEASURE_NAMES = mapOf(
    MeasureUnit.GRAM to R.string.measure_g,
    MeasureUnit.KILOGRAM to R.string.measure_kg,
    MeasureUnit.MILLIGRAM to R.string.measure_mg,
    MeasureUnit.OUNCE to R.string.measure_oz,
    MeasureUnit.POUND to R.string.measure_lb,
    MeasureUnit.MILLILITER to R.string.measure_ml,
    MeasureUnit.CENTILITER to R.string.measure_cl,
    MeasureUnit.DECILITER to R.string.measure_dl,
    MeasureUnit.LITER to R.string.measure_l,
    MeasureUnit.TEASPOON to R.string.measure_tsp,
    MeasureUnit.TABLESPOON to R.string.measure_tbsp,
    MeasureUnit.FLUID_OUNCE to R.string.measure_fl_oz,
    MeasureUnit.CUP to R.string.measure_cup,
    MeasureUnit.PINT to R.string.measure_pint,
    MeasureUnit.QUART to R.string.measure_quart,
    MeasureUnit.GALLON to R.string.measure_gallon,
    MeasureUnit.PINCH to R.string.measure_pinch,
    MeasureUnit.DASH to R.string.measure_dash,
    MeasureUnit.DROP to R.string.measure_drop,
    MeasureUnit.CLOVE to R.string.measure_clove,
    MeasureUnit.SLICE to R.string.measure_slice,
    MeasureUnit.PIECE to R.string.measure_piece,
    MeasureUnit.CAN to R.string.measure_can,
    MeasureUnit.JAR to R.string.measure_jar,
    MeasureUnit.PACKAGE to R.string.measure_package,
    MeasureUnit.STICK to R.string.measure_stick,
    MeasureUnit.BUNCH to R.string.measure_bunch,
    MeasureUnit.SPRIG to R.string.measure_sprig,
    MeasureUnit.HANDFUL to R.string.measure_handful,
    MeasureUnit.HEAD to R.string.measure_head,
    MeasureUnit.STALK to R.string.measure_stalk,
    MeasureUnit.LEAF to R.string.measure_leaf,
    MeasureUnit.FILLET to R.string.measure_fillet,
    MeasureUnit.STRIP to R.string.measure_strip,
    MeasureUnit.CUBE to R.string.measure_cube,
    MeasureUnit.SHEET to R.string.measure_sheet,
    MeasureUnit.BOTTLE to R.string.measure_bottle,
)

private val COUNTED_AMOUNTS = mapOf(
    MeasureUnit.PINCH to R.plurals.amount_pinch,
    MeasureUnit.DASH to R.plurals.amount_dash,
    MeasureUnit.DROP to R.plurals.amount_drop,
    MeasureUnit.CLOVE to R.plurals.amount_clove,
    MeasureUnit.SLICE to R.plurals.amount_slice,
    MeasureUnit.PIECE to R.plurals.amount_piece,
    MeasureUnit.CAN to R.plurals.amount_can,
    MeasureUnit.JAR to R.plurals.amount_jar,
    MeasureUnit.PACKAGE to R.plurals.amount_package,
    MeasureUnit.STICK to R.plurals.amount_stick,
    MeasureUnit.BUNCH to R.plurals.amount_bunch,
    MeasureUnit.SPRIG to R.plurals.amount_sprig,
    MeasureUnit.HANDFUL to R.plurals.amount_handful,
    MeasureUnit.HEAD to R.plurals.amount_head,
    MeasureUnit.STALK to R.plurals.amount_stalk,
    MeasureUnit.LEAF to R.plurals.amount_leaf,
    MeasureUnit.FILLET to R.plurals.amount_fillet,
    MeasureUnit.STRIP to R.plurals.amount_strip,
    MeasureUnit.CUBE to R.plurals.amount_cube,
    MeasureUnit.SHEET to R.plurals.amount_sheet,
    MeasureUnit.BOTTLE to R.plurals.amount_bottle,
)

/** Each unit's name in the editor's Details menu (Phase 8.17b); null is a count, "2 eggs". Every unit has one. */
@StringRes
fun measureName(unit: MeasureUnit?): Int = unit?.let { MEASURE_NAMES.getValue(it) } ?: R.string.measure_none

/** A counted unit with its number ("3 cloves"), for a line whose own word for it isn't there. Null for the rest. */
@PluralsRes
fun countedAmount(unit: MeasureUnit): Int? = COUNTED_AMOUNTS[unit]
