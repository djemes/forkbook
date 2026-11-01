package app.forkbook.core.model

import kotlinx.serialization.Serializable

/** Nutrient amounts keyed by [NutrientKey] in that key's unit (g, mg, µg, kcal). Same as Forkcast's. */
typealias Nutrients = Map<NutrientKey, Double>

/**
 * Where a food's numbers came from. Stored by enum name in `food_cache`, so never rename an entry; add
 * new ones at the end. Maps onto Forkcast's `FoodSource` (USDA, OFF, CUSTOM) for the share format.
 */
enum class FoodSource {
    /** The offline database bundled with the app. */
    USDA_BUNDLED,

    /** Online FoodData Central (Branded foods). */
    USDA,

    /** Open Food Facts. */
    OFF,

    /** Entered by the user. */
    CUSTOM,
}

/** One way to measure a food: one [label] weighs [grams], e.g. "cup, chopped" = 160 g. Same shape as Forkcast's. */
@Serializable
data class ServingSize(val label: String, val grams: Double)

/**
 * A food an ingredient can be matched to. [id] is `<source>:<sourceId>`, the same key `food_cache` uses,
 * so a match survives the bundled database being replaced.
 */
data class Food(
    val source: FoodSource,
    val sourceId: String,
    val name: String,
    val brand: String? = null,
    val nutrientsPer100g: Nutrients,
    val portions: List<ServingSize> = emptyList(),
    /** USDA data type (`FOUNDATION`, `SR_LEGACY`, `FNDDS`, `BRANDED`) when known; used for ranking. */
    val dataType: String? = null,
) {
    val id: String get() = foodId(source, sourceId)

    companion object {
        fun foodId(source: FoodSource, sourceId: String) = "${source.name}:$sourceId"
    }
}

/** Scales per-100 g nutrients to an amount in grams (Forkcast's `forGrams`). */
fun Nutrients.forGrams(grams: Double): Nutrients = mapValues { (_, per100) -> per100 * grams / 100.0 }

operator fun Nutrients.plus(other: Nutrients): Nutrients =
    (keys + other.keys).associateWith { (this[it] ?: 0.0) + (other[it] ?: 0.0) }

fun Iterable<Nutrients>.sumNutrients(): Nutrients = fold(emptyMap()) { acc, n -> acc + n }
