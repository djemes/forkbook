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
}
