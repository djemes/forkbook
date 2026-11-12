package app.forkbook.core.data.nutrition

import app.forkbook.core.domain.ingredient.IngredientLineParser
import app.forkbook.core.domain.ingredient.IngredientSplitter
import app.forkbook.core.domain.ingredient.ParsedIngredient
import app.forkbook.core.domain.nutrition.GramResolver
import app.forkbook.core.domain.nutrition.NutritionCalculator
import app.forkbook.core.model.Food
import app.forkbook.core.model.GramsSource
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.MatchStatus
import app.forkbook.core.model.MeasureUnit
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.Recipe
import javax.inject.Inject
import javax.inject.Singleton

/** A recipe with every ingredient parsed, matched and weighed as far as possible, and the foods it uses. */
data class ResolvedRecipe(val recipe: Recipe, val foods: Map<String, Food>)

/** What the Library filters on (LIB-5) and Ask limits (DSC-2): per serving, stored with the recipe. */
data class NutritionSummary(
    val kcalPerServing: Double?,
    val proteinGPerServing: Double?,
    val status: NutritionStatus,
    val carbsGPerServing: Double? = null,
    val fatGPerServing: Double? = null,
)

/**
 * The ingredient pipeline (planning/ARCHITECTURE.md §4): parse → match → grams → nutrients. Numbers only
 * come from food databases (CLAUDE.md rule 2); nothing here calls AI or the network. An import's AI hints
 * ([Ingredient.aiName], [Ingredient.aiGrams]) are tried last: a name to look up, and an amount marked "≈ estimate".
 *
 * Since recipe format 2 (Phase 8.17) a line has its parts. One that comes with them ([Ingredient.hasParts]: from
 * Forkbook's recipe JSON, or split at an earlier save) keeps them, and its amount and unit are what gets weighed. One
 * without (typed, or its text changed in the editor) is split by [IngredientSplitter].
 */
@Singleton
@Suppress("TooManyFunctions") // The ingredient pipeline (planning/ARCHITECTURE.md §4), a function per step.
class NutritionRepository @Inject constructor(private val foods: FoodRepository) {

    /**
     * Parses and matches [recipe]'s ingredients. A line whose text didn't change since [previous] keeps its
     * food and, when the user set it, its weight. With [persist], new matches are snapshotted to `food_cache`;
     * without it (the editor's live preview) nothing is written.
     */
    suspend fun resolve(recipe: Recipe, previous: Recipe? = null, persist: Boolean = true): ResolvedRecipe {
        val before = previous?.ingredients.orEmpty().associateBy { it.id }
        val used = mutableMapOf<String, Food>()
        val ingredients = recipe.ingredients.map { ingredient ->
            // Same text as stored: the line's match and weight stand, including a choice made just now.
            val unchanged = ingredient.takeIf { before[it.id]?.originalText == it.originalText }
            resolveLine(ingredient, unchanged, persist)?.also { (_, food) -> food?.let { used[it.id] = it } }?.first ?: ingredient
        }
        return ResolvedRecipe(recipe.copy(ingredients = ingredients), used)
    }

    private suspend fun resolveLine(ingredient: Ingredient, unchanged: Ingredient?, persist: Boolean): Pair<Ingredient, Food?>? {
        val parsed = withParts(ingredient)
        val p = effective(parsed)
        if (p.notCounted) return parsed.copy(grams = null, gramsSource = null, foodId = null, matchStatus = MatchStatus.NOT_COUNTED, matchConfidence = null) to null
        val kept = unchanged?.foodId?.let { foods.food(it) }
        val match = if (kept == null) findFood(parsed, p) else null
        val food = kept ?: match?.food?.let { if (persist) foods.snapshot(it) else it }
        val confidence = if (kept != null) unchanged.matchConfidence else match?.confidence
        val userGrams = unchanged?.takeIf { it.gramsSource == GramsSource.USER }?.grams
        val grams = if (userGrams != null) GramResolver.Result(userGrams, GramsSource.USER) else weigh(p, food) ?: aiGrams(ingredient, unchanged)
        return parsed.copy(
            grams = grams?.grams,
            gramsSource = grams?.source,
            foodId = food?.id,
            matchStatus = when {
                food == null -> MatchStatus.UNMATCHED
                grams?.source == GramsSource.AI_ESTIMATE -> MatchStatus.ESTIMATED_AMOUNT
                else -> MatchStatus.MATCHED
            },
            matchConfidence = confidence,
        ) to food
    }

    /** The line with its parts: its own when it has them, else the rules'. The as-written name and unit word are always the line's. */
    private fun withParts(ingredient: Ingredient): Ingredient {
        if (!ingredient.hasParts) {
            val split = IngredientSplitter.split(ingredient.originalText)
            return ingredient.withParts(split.toParts()).copy(
                // A line the rules can't name still has what was written.
                canonicalName = split.canonicalName.ifBlank { split.name.lowercase() },
                name = split.name,
                unitRaw = split.unitRaw,
                notCounted = split.notCounted,
            )
        }
        val p = IngredientLineParser.parse(ingredient.originalText)
        return ingredient.copy(
            name = p.name.ifBlank { ingredient.canonicalName.orEmpty() },
            unitRaw = p.unitRaw?.takeIf { p.unit?.name == ingredient.unit },
            // A pinch and "for frying" are the line's own words, whoever gave the parts.
            notCounted = ingredient.toTaste || ingredient.isOptional || p.notCounted,
        )
    }

    /**
     * What gets matched and weighed for a line that has its parts: the line as the rules read it (the size, a weight
     * in brackets), with the amount, unit and flags the parts say.
     */
    private fun effective(ingredient: Ingredient): ParsedIngredient {
        val p = IngredientLineParser.parse(ingredient.originalText)
        val amounts = if (ingredient.quantity != null) {
            p.copy(quantity = ingredient.quantity, quantityMax = ingredient.quantityMax, unit = MeasureUnit.entries.firstOrNull { it.name == ingredient.unit })
        } else {
            p
        }
        return amounts.copy(isOptional = ingredient.isOptional, notCounted = ingredient.notCounted, toTaste = ingredient.toTaste)
    }

    /** By the name as written, then the canonical name, then an AI's hint. */
    private suspend fun findFood(line: Ingredient, p: ParsedIngredient): FoodRepository.Match? = match(p) ?: canonicalMatch(line, p) ?: aiMatch(line)

    /** The canonical name, when the name as written found nothing: "EVOO" is "extra virgin olive oil". */
    private suspend fun canonicalMatch(ingredient: Ingredient, p: ParsedIngredient): FoodRepository.Match? =
        ingredient.canonicalName?.takeIf { !it.equals(p.name, ignoreCase = true) }?.let { foods.match(it) }

    /** The AI's name for a line the database couldn't place, then its search words (NUT-3). */
    private suspend fun aiMatch(ingredient: Ingredient): FoodRepository.Match? =
        listOfNotNull(ingredient.aiName, ingredient.aiQuery).firstNotNullOfOrNull { foods.matchAiName(it) }

    /** An AI's estimate of the amount, kept while the line's text stays the same: shown as "≈ estimate" (NUT-4). */
    private fun aiGrams(ingredient: Ingredient, unchanged: Ingredient?): GramResolver.Result? {
        val grams = unchanged?.takeIf { it.gramsSource == GramsSource.AI_ESTIMATE }?.grams ?: ingredient.aiGrams
        return grams?.takeIf { it > 0 }?.let { GramResolver.Result(it, GramsSource.AI_ESTIMATE) }
    }

    /**
     * Whether a line needs an AI's hint: it counts, and the database or the rules can't find its food or weigh it. The
     * import asks about these lines only, in one batch (CLAUDE.md rule 3).
     */
    suspend fun needsHint(text: String): Boolean {
        val p = IngredientLineParser.parse(text)
        if (p.notCounted || p.name.isBlank()) return false
        val food = match(p)?.food ?: return true
        return p.quantity != null && weigh(p, food) == null
    }

    /**
     * The food for a parsed line. A can is canned food: "1 (14.5 oz) can diced tomatoes" looks for canned
     * tomatoes first, since "diced" was taken off as preparation.
     */
    suspend fun match(p: ParsedIngredient): FoodRepository.Match? {
        val canned = p.unit == MeasureUnit.CAN && !p.name.contains("canned", ignoreCase = true)
        return (if (canned) foods.match("canned ${p.name}") else null) ?: foods.match(p.name)
    }

    private fun weigh(p: ParsedIngredient, food: Food?): GramResolver.Result? = GramResolver.resolve(p, food?.portions.orEmpty(), food?.name)

    /** The foods [recipe]'s ingredients point to, from their snapshots. */
    suspend fun foodsFor(recipe: Recipe): Map<String, Food> = foods.foods(recipe.ingredients.mapNotNull { it.foodId }.toSet())

    /** The user picked [food] for one ingredient: remember it, snapshot it, and re-weigh the line. */
    suspend fun choose(recipe: Recipe, ingredientId: String, food: Food): Recipe {
        val stored = foods.snapshot(food)
        return recipe.copy(
            ingredients = recipe.ingredients.map { ing ->
                if (ing.id != ingredientId) return@map ing
                val line = withParts(ing)
                val p = effective(line)
                foods.remember(p.name, stored)
                val grams = ing.takeIf { it.gramsSource == GramsSource.USER }?.grams?.let { GramResolver.Result(it, GramsSource.USER) }
                    ?: weigh(p, stored) ?: aiGrams(ing, ing)
                line.copy(
                    foodId = stored.id,
                    matchStatus = if (grams?.source == GramsSource.AI_ESTIMATE) MatchStatus.ESTIMATED_AMOUNT else MatchStatus.MATCHED,
                    matchConfidence = 1.0,
                    grams = grams?.grams,
                    gramsSource = grams?.source,
                )
            },
        )
    }

    /** The user typed the weight of one ingredient (null puts it back to the calculated weight). */
    suspend fun setGrams(recipe: Recipe, ingredientId: String, grams: Double?): Recipe {
        val foodsById = foodsFor(recipe)
        return recipe.copy(
            ingredients = recipe.ingredients.map { ing ->
                if (ing.id != ingredientId) return@map ing
                if (grams != null && grams > 0) return@map ing.copy(grams = grams, gramsSource = GramsSource.USER)
                val auto = weigh(effective(withParts(ing)), ing.foodId?.let { foodsById[it] })
                ing.copy(grams = auto?.grams, gramsSource = auto?.source)
            },
        )
    }

    /** Nutrition from stored weights and food snapshots; [scale] for a scaled recipe in cooking mode. */
    fun calculate(recipe: Recipe, foodsById: Map<String, Food>, scale: Double = 1.0): NutritionCalculator.Result =
        NutritionCalculator.calculate(
            lines = recipe.ingredients.map { ing ->
                NutritionCalculator.Line(
                    grams = ing.grams,
                    per100g = ing.foodId?.let { foodsById[it] }?.nutrientsPer100g,
                    notCounted = ing.notCounted || ing.matchStatus == MatchStatus.NOT_COUNTED,
                )
            },
            servings = recipe.servings,
            cookedWeightG = recipe.cookedWeightG,
            scale = scale,
        )

    fun summary(result: NutritionCalculator.Result) = NutritionSummary(
        kcalPerServing = result[NutrientKey.ENERGY_KCAL].amount,
        proteinGPerServing = result[NutrientKey.PROTEIN_G].amount,
        status = result.status,
        carbsGPerServing = result[NutrientKey.CARBS_G].amount,
        fatGPerServing = result[NutrientKey.FAT_G].amount,
    )
}
