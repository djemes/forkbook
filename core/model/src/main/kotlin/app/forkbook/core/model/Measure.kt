package app.forkbook.core.model

import kotlinx.serialization.Serializable

/** What a [MeasureUnit] measures. */
enum class Dimension { MASS, VOLUME, COUNT }

/**
 * Canonical units for ingredient amounts. Stored by enum name in `recipe_ingredient.unit`, so never rename
 * an entry; add new ones at the end. [factor] converts one unit to grams (mass) or millilitres (volume);
 * COUNT units have none and are weighed through the food's USDA portions ("1 clove", "1 can").
 * US customary volumes (cup = 236.588 ml), as in USDA's portions.
 */
@Serializable
enum class MeasureUnit(val dimension: Dimension, val factor: Double = 0.0) {
    GRAM(Dimension.MASS, 1.0),
    KILOGRAM(Dimension.MASS, 1000.0),
    MILLIGRAM(Dimension.MASS, 0.001),
    OUNCE(Dimension.MASS, 28.349523125),
    POUND(Dimension.MASS, 453.59237),

    MILLILITER(Dimension.VOLUME, 1.0),
    CENTILITER(Dimension.VOLUME, 10.0),
    DECILITER(Dimension.VOLUME, 100.0),
    LITER(Dimension.VOLUME, 1000.0),
    TEASPOON(Dimension.VOLUME, 4.92892159375),
    TABLESPOON(Dimension.VOLUME, 14.78676478125),
    FLUID_OUNCE(Dimension.VOLUME, 29.5735295625),
    CUP(Dimension.VOLUME, 236.5882365),
    PINT(Dimension.VOLUME, 473.176473),
    QUART(Dimension.VOLUME, 946.352946),
    GALLON(Dimension.VOLUME, 3785.411784),

    PINCH(Dimension.COUNT),
    DASH(Dimension.COUNT),
    DROP(Dimension.COUNT),
    CLOVE(Dimension.COUNT),
    SLICE(Dimension.COUNT),
    PIECE(Dimension.COUNT),
    CAN(Dimension.COUNT),
    JAR(Dimension.COUNT),
    PACKAGE(Dimension.COUNT),
    STICK(Dimension.COUNT),
    BUNCH(Dimension.COUNT),
    SPRIG(Dimension.COUNT),
    HANDFUL(Dimension.COUNT),
    HEAD(Dimension.COUNT),
    STALK(Dimension.COUNT),
    LEAF(Dimension.COUNT),
    FILLET(Dimension.COUNT),
    STRIP(Dimension.COUNT),
    CUBE(Dimension.COUNT),
    SHEET(Dimension.COUNT),
    BOTTLE(Dimension.COUNT),
    ;

    val isMass: Boolean get() = dimension == Dimension.MASS
    val isVolume: Boolean get() = dimension == Dimension.VOLUME
}

/** How amounts are shown (CK-8). Applied at display time only; stored amounts never change. */
enum class EnergyUnit { KCAL, KJ }

@Serializable
enum class UnitSystem {
    AS_WRITTEN,
    METRIC,
    US,
    ;

    companion object {
        private val US_CUSTOMARY_COUNTRIES = setOf("US", "LR", "MM")

        /** First run's suggestion, from the phone's region: never [AS_WRITTEN], which is cooking mode's chip. */
        fun forCountry(country: String): UnitSystem = if (country.uppercase() in US_CUSTOMARY_COUNTRIES) US else METRIC
    }
}
