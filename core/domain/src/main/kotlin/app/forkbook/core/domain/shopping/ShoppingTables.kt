package app.forkbook.core.domain.shopping

import app.forkbook.core.model.MeasureUnit
import app.forkbook.core.model.UnitSystem

/**
 * The shopping list's two small tables (Phase 8.17), kept here as data: how a measure of a food turns into what's
 * counted when the rows add up, and how a total is bought ("15 cloves" is about 2 heads). Keyed by [Aisles.key], in
 * English and Portuguese. Anything not here is never converted across dimensions.
 */
object ShoppingTables {

    /** One volume of [name] counts as [countPerMl] of [unit] (null: a plain count). */
    data class Cross(val unit: MeasureUnit?, val countPerMl: Double)

    /** [each] of [from] is one [to]: 10 cloves are a head. [system]: only in that unit system, null in both. */
    data class Hint(val from: MeasureUnit?, val to: MeasureUnit, val each: Double, val system: UnitSystem? = null)

    // VERIFY: kitchen rules of thumb, not measured. A teaspoon of minced garlic is about one clove.
    private val GARLIC_CROSS = Cross(MeasureUnit.CLOVE, 1.0 / MeasureUnit.TEASPOON.factor)

    private val CROSS = mapOf("garlic" to GARLIC_CROSS, "alho" to GARLIC_CROSS)

    // VERIFY: a head of garlic has about 10 cloves; a US stick of butter is 8 tablespoons (113 g).
    private val GARLIC_HEAD = Hint(MeasureUnit.CLOVE, MeasureUnit.HEAD, 10.0)
    private val BUTTER_STICK_ML = Hint(MeasureUnit.MILLILITER, MeasureUnit.STICK, 8 * MeasureUnit.TABLESPOON.factor, UnitSystem.US)
    private val BUTTER_STICK_G = Hint(MeasureUnit.GRAM, MeasureUnit.STICK, BUTTER_STICK_GRAMS, UnitSystem.US)

    private val HINTS = mapOf(
        "garlic" to listOf(GARLIC_HEAD),
        "alho" to listOf(GARLIC_HEAD),
        "butter" to listOf(BUTTER_STICK_ML, BUTTER_STICK_G),
        "unsalted butter" to listOf(BUTTER_STICK_ML, BUTTER_STICK_G),
        "salted butter" to listOf(BUTTER_STICK_ML, BUTTER_STICK_G),
    )

    /** How a volume of the food [key] names is counted, when the table knows. */
    fun cross(key: String): Cross? = CROSS[key]

    /** How the food [key] names is bought, when the table knows. */
    fun hints(key: String): List<Hint> = HINTS[key].orEmpty()

    private const val BUTTER_STICK_GRAMS = 113.0

    /**
     * Names that are the same thing to buy, by name key (owner, 2026-11-13): extra virgin olive oil is what most kitchens
     * buy as olive oil, so one row holds both. Small on purpose; anything else the user merges by hand.
     */
    private val SAME_BUY = mapOf(
        "extra virgin olive oil" to "olive oil",
        "azeite extra virgem" to "azeite",
        "azeite extravirgem" to "azeite",
        "azeite de oliva extra virgem" to "azeite",
        "azeite de oliva" to "azeite",
    )

    /** The key [key] is bought under: itself, or the name it's the same thing as. */
    fun sameBuy(key: String): String = SAME_BUY[key] ?: key
}
