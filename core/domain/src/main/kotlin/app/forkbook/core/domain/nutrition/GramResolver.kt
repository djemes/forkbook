package app.forkbook.core.domain.nutrition

import app.forkbook.core.domain.ingredient.IngredientNames
import app.forkbook.core.domain.ingredient.ParsedIngredient
import app.forkbook.core.domain.ingredient.UnitWords
import app.forkbook.core.model.Dimension
import app.forkbook.core.model.GramsSource
import app.forkbook.core.model.MeasureUnit
import app.forkbook.core.model.ServingSize

/**
 * An ingredient's weight in grams (NUT-4): the stated weight, else the volume or count × the food's USDA
 * portion, else a density for common liquids, else unknown. AI estimates come later (Phase 5) and are
 * always flagged.
 */
object GramResolver {

    data class Result(val grams: Double, val source: GramsSource)

    private val PREP_WORDS = setOf("chopped", "sliced", "diced", "grated", "shredded", "mashed", "minced", "packed", "sifted", "melted", "whole", "pieces", "cubed", "crumbled")
    internal val CONTAINER_WORDS = setOf("package", "packet", "can", "jar", "bottle", "box", "bag", "container", "carton", "envelope", "pouch", "tub", "bar", "stick", "roll")
    private val GENERIC_COUNT_WORDS = listOf("whole", "each", "piece", "unit", "item", "fruit", "regular")
    private val UNIT_LABELS: Map<MeasureUnit, List<String>> = mapOf(
        MeasureUnit.CLOVE to listOf("clove"),
        MeasureUnit.SLICE to listOf("slice", "rasher"),
        MeasureUnit.STRIP to listOf("strip", "slice"),
        MeasureUnit.STICK to listOf("stick"),
        MeasureUnit.CAN to listOf("can"),
        MeasureUnit.JAR to listOf("jar"),
        MeasureUnit.PACKAGE to listOf("package", "packet", "box", "bag", "container", "carton", "envelope"),
        MeasureUnit.BOTTLE to listOf("bottle"),
        MeasureUnit.BUNCH to listOf("bunch"),
        MeasureUnit.SPRIG to listOf("sprig"),
        MeasureUnit.HEAD to listOf("head"),
        MeasureUnit.STALK to listOf("stalk", "rib"),
        MeasureUnit.LEAF to listOf("leaf", "leave"),
        MeasureUnit.FILLET to listOf("fillet", "filet"),
        MeasureUnit.CUBE to listOf("cube"),
        MeasureUnit.SHEET to listOf("sheet"),
        MeasureUnit.PIECE to listOf("piece"),
        MeasureUnit.HANDFUL to listOf("handful"),
    )

    /** Half a cup: a stick of butter when the food has no "stick" portion. */
    private const val STICK_ML = 118.29411825

    fun resolve(p: ParsedIngredient, portions: List<ServingSize>, foodName: String? = null): Result? {
        val qty = p.countedQuantity
        val unit = p.unit
        drainedCan(p, portions)?.let { return it }
        return when {
            unit?.isMass == true && qty != null -> Result(qty * unit.factor, GramsSource.STATED)
            p.statedGrams != null -> Result(p.statedGrams, GramsSource.STATED)
            unit?.isVolume == true && qty != null -> byVolume(qty * unit.factor, unit, p, portions, foodName)
            p.statedMl != null -> byVolume(p.statedMl, MeasureUnit.MILLILITER, p, portions, foodName)
            qty == null -> null
            unit != null && unit.dimension == Dimension.COUNT -> byCountUnit(qty, unit, p, portions, foodName)
            else -> byCount(qty, p, portions)
        }
    }

    /**
     * "1 (15 oz) can chickpeas, drained": the label's 15 oz includes the liquid poured away. USDA weighs a
     * drained can ("can drained solids" = 253 g), which is what's eaten.
     */
    private fun drainedCan(p: ParsedIngredient, portions: List<ServingSize>): Result? {
        if (p.unit != MeasureUnit.CAN || p.preparation?.contains("drain", ignoreCase = true) != true) return null
        val drained = portions.firstOrNull { s -> s.label.contains("can", ignoreCase = true) && s.label.contains("drained", ignoreCase = true) } ?: return null
        return Result((p.countedQuantity ?: 1.0) * drained.grams, GramsSource.USDA_PORTION)
    }

    /** Grams per millilitre of this food, from its volume portions or the density table. Used by unit conversion too. */
    fun gramsPerMl(portions: List<ServingSize>, preferred: MeasureUnit? = null, prep: String? = null, foodName: String? = null): Pair<Double, GramsSource>? {
        val volumes = portions.mapNotNull { s -> UnitWords.leadingUnit(s.label)?.takeIf { it.first.isVolume }?.let { Triple(s, it.first, it.second) } }
        if (volumes.isNotEmpty()) {
            val prepWords = prep.orEmpty().lowercase().split(Regex("""[\s,]+""")).filter { it in PREP_WORDS }.toSet()
            val best = volumes.maxBy { (_, u, rest) -> volumeScore(u, rest, preferred, prepWords) }
            return best.first.grams / best.second.factor to GramsSource.USDA_PORTION
        }
        return Densities.gramsPerMl(foodName)?.let { it to GramsSource.DENSITY }
    }

    private fun volumeScore(unit: MeasureUnit, rest: String, preferred: MeasureUnit?, prepWords: Set<String>): Double {
        val restWords = rest.lowercase().split(Regex("""[^a-z]+""")).filter { it.isNotBlank() }.toSet()
        var score = 0.0
        if (unit == preferred) score += 3
        if (unit == MeasureUnit.CUP) score += 1
        if (prepWords.isNotEmpty() && restWords.any { it in prepWords }) score += 4
        if (prepWords.isEmpty() && restWords.isEmpty()) score += 2
        if (prepWords.isEmpty() && restWords.any { it in PREP_WORDS && it != "whole" }) score -= 1
        // "1 cup strawberries": whole is the plain reading.
        if (prepWords.isEmpty() && "whole" in restWords) score += 0.5
        return score
    }

    private fun byVolume(ml: Double, unit: MeasureUnit, p: ParsedIngredient, portions: List<ServingSize>, foodName: String?): Result? {
        val (gPerMl, source) = gramsPerMl(portions, unit, p.preparation, foodName ?: p.name) ?: return null
        return Result(ml * gPerMl, source)
    }

    private fun byCountUnit(qty: Double, unit: MeasureUnit, p: ParsedIngredient, portions: List<ServingSize>, foodName: String?): Result? {
        val words = UNIT_LABELS[unit].orEmpty()
        val candidates = portions.filter { s -> PortionPicks.labelWords(s.label).any { w -> words.any { w == it || IngredientNames.singular(w) == it } } }
        if (candidates.isNotEmpty()) {
            val best = PortionPicks.pickBySize(candidates, p.size ?: "medium") ?: candidates.first()
            return Result(qty * best.grams, GramsSource.USDA_PORTION)
        }
        if (unit == MeasureUnit.STICK) return byVolume(qty * STICK_ML, MeasureUnit.CUP, p, portions, foodName)
        return null
    }

    /** "2 eggs", "1 large onion", "juice of 1 lemon". */
    private fun byCount(qty: Double, p: ParsedIngredient, portions: List<ServingSize>): Result? {
        val countable = portions.filter(PortionPicks::isCountPortion)
        val chosen = PortionPicks.pickBySize(countable, p.size ?: defaultSize(p.name))
            ?: PortionPicks.byName(countable, p.name)
            ?: countable.firstOrNull { s -> PortionPicks.labelWords(s.label).firstOrNull() in GENERIC_COUNT_WORDS }
            ?: countable.firstOrNull { !it.label.equals("Quantity not specified", ignoreCase = true) && !it.label.contains("slice", ignoreCase = true) }
            ?: countable.firstOrNull()
            ?: return null
        return Result(qty * chosen.grams, GramsSource.USDA_PORTION)
    }

    /** US recipes mean large eggs. Everything else defaults to medium. */
    private fun defaultSize(name: String): String {
        val words = IngredientNames.searchWords(name)
        return if ("egg" in words || "yolk" in words) "large" else "medium"
    }

}

/** Densities for common liquids whose USDA entry has no volume portion. g/ml. */
internal object Densities {
    private val TABLE = listOf(
        "honey" to 1.42, "molasses" to 1.40, "syrup" to 1.33, "oil" to 0.92, "milk" to 1.03, "cream" to 1.0,
        "broth" to 1.0, "stock" to 1.0, "water" to 1.0, "juice" to 1.04, "vinegar" to 1.01, "wine" to 0.99,
        "beer" to 1.01, "soy sauce" to 1.15, "sauce" to 1.05,
    )

    fun gramsPerMl(name: String?): Double? {
        val n = name?.lowercase() ?: return null
        return TABLE.firstOrNull { (word, _) -> Regex("""\b${Regex.escape(word)}\b""").containsMatchIn(n) }?.second
    }
}
