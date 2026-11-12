package app.forkbook.core.importer

import app.forkbook.core.domain.ingredient.IngredientSplitter
import app.forkbook.core.model.Aisle
import app.forkbook.core.model.MeasureUnit
import app.forkbook.core.model.UnitSystem

/**
 * The words recipe format 2 uses for units, aisles and unit systems (Phase 8.17; `docs/IMPORT_FORMAT.md`). They're
 * part of the format: a word is never renamed, and a new [MeasureUnit] or [Aisle] gets its word here.
 */
object RecipeFormat {

    /** Every [MeasureUnit] by its word in the format, in the order the AI template lists them. */
    val UNITS: Map<String, MeasureUnit> = linkedMapOf(
        "tsp" to MeasureUnit.TEASPOON,
        "tbsp" to MeasureUnit.TABLESPOON,
        "cup" to MeasureUnit.CUP,
        "fl_oz" to MeasureUnit.FLUID_OUNCE,
        "pint" to MeasureUnit.PINT,
        "quart" to MeasureUnit.QUART,
        "gallon" to MeasureUnit.GALLON,
        "ml" to MeasureUnit.MILLILITER,
        "cl" to MeasureUnit.CENTILITER,
        "dl" to MeasureUnit.DECILITER,
        "l" to MeasureUnit.LITER,
        "mg" to MeasureUnit.MILLIGRAM,
        "g" to MeasureUnit.GRAM,
        "kg" to MeasureUnit.KILOGRAM,
        "oz" to MeasureUnit.OUNCE,
        "lb" to MeasureUnit.POUND,
        "clove" to MeasureUnit.CLOVE,
        "piece" to MeasureUnit.PIECE,
        "slice" to MeasureUnit.SLICE,
        "can" to MeasureUnit.CAN,
        "jar" to MeasureUnit.JAR,
        "package" to MeasureUnit.PACKAGE,
        "bottle" to MeasureUnit.BOTTLE,
        "bunch" to MeasureUnit.BUNCH,
        "sprig" to MeasureUnit.SPRIG,
        "stalk" to MeasureUnit.STALK,
        "leaf" to MeasureUnit.LEAF,
        "head" to MeasureUnit.HEAD,
        "stick" to MeasureUnit.STICK,
        "fillet" to MeasureUnit.FILLET,
        "strip" to MeasureUnit.STRIP,
        "cube" to MeasureUnit.CUBE,
        "sheet" to MeasureUnit.SHEET,
        "handful" to MeasureUnit.HANDFUL,
        "pinch" to MeasureUnit.PINCH,
        "dash" to MeasureUnit.DASH,
        "drop" to MeasureUnit.DROP,
    )

    /** Every [Aisle] by its word in the format: its name in lowercase. */
    val AISLES: Map<String, Aisle> = Aisle.entries.associateBy { it.name.lowercase() }

    /**
     * The unit [word] names: the format's own word, or one a chat writes out of habit ("tablespoons", "Tbsp.",
     * "TABLESPOON"). Null when it's no unit Forkbook knows.
     */
    fun unit(word: String): MeasureUnit? {
        val clean = word.trim().lowercase()
        return UNITS[clean] ?: MeasureUnit.entries.firstOrNull { it.name.lowercase() == clean } ?: IngredientSplitter.unitOf(word)
    }

    fun aisle(word: String): Aisle? = AISLES[word.trim().lowercase().replace(' ', '_').replace('-', '_')]

    /** "us" or "metric": how the source wrote its amounts. Anything else isn't said. */
    fun unitSystem(word: String): UnitSystem? = when (word.trim().lowercase()) {
        "us", "imperial", "us_customary" -> UnitSystem.US
        "metric" -> UnitSystem.METRIC
        else -> null
    }
}
