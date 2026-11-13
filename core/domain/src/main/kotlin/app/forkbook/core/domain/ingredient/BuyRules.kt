package app.forkbook.core.domain.ingredient

import app.forkbook.core.model.BuyItem
import app.forkbook.core.model.MeasureUnit
import kotlin.math.round

/**
 * What to buy when it isn't the ingredient itself (recipe format 2, Phase 8.17): a lemon for lemon juice or zest, an
 * egg for a yolk. A small table on purpose: anything not here is bought as it's named. English and Portuguese.
 *
 * A count is exact ("juice of 2 lemons" is 2 lemons). A spoon or cup measure is worked out from how much one fruit
 * gives, and marked as an estimate.
 */
object BuyRules {

    /** One fruit's juice and zest in millilitres, or null when only a count of fruit says how many to buy. */
    private class Fruit(val name: String, val juiceMl: Double?, val zestMl: Double?)

    private val TBSP = MeasureUnit.TABLESPOON.factor
    private val TSP = MeasureUnit.TEASPOON.factor

    // VERIFY: kitchen rules of thumb, not measured. A lemon or lime gives 2 tablespoons of juice; a lemon 1 tablespoon
    // of zest, a lime 2 teaspoons, an orange 2 tablespoons.
    private val LEMON = Fruit("lemon", juiceMl = 2 * TBSP, zestMl = TBSP)
    private val LIME = Fruit("lime", juiceMl = 2 * TBSP, zestMl = 2 * TSP)

    // Orange and grapefruit juice by the cup is bought as juice.
    private val ORANGE = Fruit("orange", juiceMl = null, zestMl = 2 * TBSP)

    // Brazil's "limão" is the small green one.
    private val LIMAO = Fruit("limão", juiceMl = 2 * TBSP, zestMl = 2 * TSP)

    private val FRUITS = mapOf(
        "lemon" to LEMON,
        "lime" to LIME,
        "orange" to ORANGE,
        "grapefruit" to Fruit("grapefruit", juiceMl = null, zestMl = null),
        "limão" to LIMAO,
        "limao" to LIMAO,
        "laranja" to Fruit("laranja", juiceMl = null, zestMl = 2 * TBSP),
        "tangerina" to Fruit("tangerina", juiceMl = null, zestMl = null),
    )

    private val FRUIT = FRUITS.keys.joinToString("|")
    private const val FRESH = """(?:fresh |freshly squeezed |fresh-squeezed )?"""
    private const val ZEST = """(?:zest|rind|peel)"""

    private val JUICE = Regex("""^$FRESH($FRUIT) juice$""")
    private val ZEST_ONLY = Regex("""^$FRESH($FRUIT) $ZEST$""")
    private val JUICE_AND_ZEST = Regex("""^$FRESH($FRUIT) (?:juice and $ZEST|$ZEST and juice)$""")
    private val JUICE_PT = Regex("""^(?:suco|sumo|caldo) de ($FRUIT)(?: \p{L}+)?$""")
    private val ZEST_PT = Regex("""^(?:raspa|raspas|casca) de ($FRUIT)(?: \p{L}+)?$""")
    private val JUICE_AND_ZEST_PT = Regex("""^(?:suco e raspas?|raspas? e suco) de ($FRUIT)(?: \p{L}+)?$""")

    private val EGG_PART = Regex("""^(?:large |medium |small )?egg (?:yolk|white)$""")
    private val EGG_PART_PT = Regex("""^(?:gema|clara)(?: de ovo)?$""")

    /**
     * What to buy for the food [canonical] names (lowercase, singular), in the amount the line gives. Null when it's
     * bought as itself.
     */
    fun of(canonical: String, quantity: Double?, quantityMax: Double?, unit: MeasureUnit?): BuyItem? {
        val name = canonical.trim().lowercase()
        // A range buys for its upper end.
        val amount = quantityMax ?: quantity
        fun fruit(vararg regexes: Regex) = regexes.firstNotNullOfOrNull { it.find(name) }?.let { FRUITS.getValue(it.groupValues[1]) }
        val juice = fruit(JUICE, JUICE_PT)
        val zest = fruit(ZEST_ONLY, ZEST_PT)
        val both = fruit(JUICE_AND_ZEST, JUICE_AND_ZEST_PT)
        return when {
            juice != null -> fromFruit(juice, juice.juiceMl, amount, unit)
            zest != null -> fromFruit(zest, zest.zestMl, amount, unit)
            both != null -> fromFruit(both, null, amount, unit)
            EGG_PART.matches(name) -> counted("egg", amount, unit)
            EGG_PART_PT.matches(name) -> counted("ovo", amount, unit)
            else -> null
        }
    }

    /** What part of a fruit a line uses (the shopping list's juice-and-zest rows), by its canonical [name]. */
    enum class Use { JUICE, ZEST, BOTH }

    /**
     * Which part of the fruit [canonical] is, or null when it's the whole thing or no fruit: a lemon's juice and zest
     * come from the same lemons, so the list buys for the larger of the two, not their sum.
     */
    fun use(canonical: String): Use? {
        val name = canonical.trim().lowercase()
        return when {
            JUICE_AND_ZEST.containsMatchIn(name) || JUICE_AND_ZEST_PT.containsMatchIn(name) -> Use.BOTH
            JUICE.containsMatchIn(name) || JUICE_PT.containsMatchIn(name) -> Use.JUICE
            ZEST_ONLY.containsMatchIn(name) || ZEST_PT.containsMatchIn(name) -> Use.ZEST
            else -> null
        }
    }

    /** [mlEach]: how much of it one fruit gives, or null when only a count can say how many to buy. */
    private fun fromFruit(fruit: Fruit, mlEach: Double?, amount: Double?, unit: MeasureUnit?): BuyItem? = when {
        // "Juice of 2 lemons".
        unit == null -> BuyItem(fruit.name, amount)
        unit.isVolume && mlEach != null && amount != null -> BuyItem(fruit.name, round(amount * unit.factor / mlEach * HUNDRED) / HUNDRED, estimate = true)
        // A cup of orange juice is bought as juice.
        unit.isVolume && mlEach == null -> null
        else -> BuyItem(fruit.name, estimate = true)
    }

    /** "2 egg yolks" is 2 eggs. Measured any other way, the line stays what to buy. */
    private fun counted(name: String, amount: Double?, unit: MeasureUnit?): BuyItem? = if (unit == null) BuyItem(name, amount) else null

    private const val HUNDRED = 100.0
}
