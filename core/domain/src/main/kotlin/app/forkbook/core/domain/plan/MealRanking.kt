package app.forkbook.core.domain.plan

import app.forkbook.core.domain.taste.DietRules
import app.forkbook.core.domain.taste.FocusWords
import app.forkbook.core.domain.taste.RecipeCheck
import app.forkbook.core.domain.taste.RecipeTraits
import app.forkbook.core.domain.taste.TasteProfile
import app.forkbook.core.model.CuisineGroup
import app.forkbook.core.model.DietFocus
import app.forkbook.core.model.MealKind
import app.forkbook.core.model.MealNumbers
import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.Rating
import app.forkbook.core.model.RecipeSummary
import app.forkbook.core.model.TasteKind
import app.forkbook.core.model.TasteSubject
import app.forkbook.core.model.TypeGroup
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** A recipe with what its words say. [estimated] when an AI estimated the amount of an ingredient. */
data class PlanRecipe(val recipe: RecipeSummary, val traits: RecipeTraits, val estimated: Boolean = false) {
    /** Per serving, as a plan shows them. */
    val numbers: MealNumbers
        get() = MealNumbers(
            recipe.kcalPerServing, recipe.proteinGPerServing, recipe.carbsGPerServing, recipe.fatGPerServing, recipe.nutritionStatus ?: NutritionStatus.UNAVAILABLE, estimated,
        )
}

/** The meal a recipe is ranked for. */
data class MealSpot(
    val date: LocalDate,
    val meal: MealKind,
    val room: MealRoom = MealRoom(null, null),
    /** The week's other recipes: for variety, and for sharing what's bought. */
    val others: List<PlanRecipe> = emptyList(),
    /** When each recipe was last planned or cooked, by its ID. */
    val lastOn: Map<String, LocalDate> = emptyMap(),
    /** Cooked on a prep day, which is for taking longer. */
    val anyTime: Boolean = false,
)

/** A recipe for a [MealSpot], [servings] of it, with its [score]: higher is better. */
data class RankedRecipe(
    val of: PlanRecipe,
    val servings: Double,
    val check: RecipeCheck,
    val score: Double,
    /** "Not again", or with something the user doesn't like: only for the user to pick, never picked for them. */
    val unwanted: Boolean = false,
) {
    val recipe: RecipeSummary get() = of.recipe
}

/** How much each thing counts when meals are suggested (PLAN-18). All in one place, and tried on made-up weeks in `WeekFillerTest`. */
object RankWeights {
    const val FITS_KCAL = 1.0
    const val PROTEIN = 1.5
    const val LOVED = 2.0
    const val LIKED = 1.0
    const val NOT_AGAIN = -6.0
    const val LIKE = 1.0
    const val DISLIKE = -5.0
    const val THIS_WEEK = -3.0
    const val LAST_WEEK = -1.0
    const val SKIPPED_OFTEN = -1.5
    const val JUST_SWAPPED = -3.0
    const val SAME_CUISINE = -0.4
    const val SAME_MAIN = -0.8
    const val SHARED = 0.8
    const val FOCUS = 1.5
    const val UNSURE_TYPE = -0.5
    const val NO_TIME = -0.25
    const val NO_NUMBERS = -1.0

    /** Skipped this often, a recipe ranks lower. */
    const val SKIPS = 3
}

/** Ranks recipes for one meal from the user's taste and the week around it: plain arithmetic, on the phone (PLAN-17, PLAN-18). */
@Suppress("TooManyFunctions") // One small function for each thing that counts, as RankWeights lists them.
class MealRanking(private val profile: TasteProfile, private val now: Long = 0) {

    /** What can be suggested for [spot], best first. With none, nothing fits what the user set. */
    fun suggest(recipes: List<PlanRecipe>, spot: MealSpot): List<RankedRecipe> =
        recipes.mapNotNull { rank(it, spot) }.sortedWith(compareByDescending<RankedRecipe> { it.score }.thenBy { it.recipe.title }.thenBy { it.recipe.id })

    /** Null when the recipe can't be suggested for [spot]: its type, a diet style, a "Never use" food, the time, the kitchen or the room. */
    fun rank(candidate: PlanRecipe, spot: MealSpot): RankedRecipe? {
        val type = typeScore(candidate.traits.groups.type, spot.meal) ?: return null
        val check = DietRules.check(candidate.traits, profile)
        if (check.isOut || !cookable(candidate, spot)) return null
        val servings = servings(candidate.recipe, spot.room) ?: return null
        val score = type + room(candidate.recipe, servings, spot) + taste(candidate) + recent(candidate.recipe, spot) + week(candidate, spot) + focus(candidate)
        return RankedRecipe(candidate, servings, check, score, unwanted(candidate))
    }

    private fun cookable(candidate: PlanRecipe, spot: MealSpot): Boolean {
        val most = if (spot.date.dayOfWeek in WEEKEND) profile.weekendMinutes else profile.weekdayMinutes
        val minutes = candidate.recipe.totalMin
        val quick = spot.anyTime || most == null || minutes == null || minutes <= most
        return quick && candidate.traits.needs.none { it in profile.missing }
    }

    /** Dessert isn't dinner. 0 for a recipe of the meal's own kind, a little less for one that only may be, null for another. */
    private fun typeScore(type: TypeGroup, meal: MealKind): Double? {
        val own = when (meal) {
            MealKind.BREAKFAST -> setOf(TypeGroup.BREAKFAST)
            MealKind.LUNCH, MealKind.DINNER -> setOf(TypeGroup.MAINS, TypeGroup.SOUPS, TypeGroup.SALADS)
            MealKind.SNACK -> setOf(TypeGroup.SNACKS, TypeGroup.DESSERTS, TypeGroup.DRINKS)
        }
        val maybe = if (meal == MealKind.BREAKFAST || meal == MealKind.SNACK) setOf(TypeGroup.BREAD, TypeGroup.OTHER) else setOf(TypeGroup.OTHER)
        return when (type) {
            in own -> 0.0
            in maybe -> RankWeights.UNSURE_TYPE
            else -> null
        }
    }

    private fun exact(recipe: RecipeSummary) = recipe.nutritionStatus == NutritionStatus.CALCULATED || recipe.nutritionStatus == NutritionStatus.STATED_BY_SOURCE

    /** One serving when it fits, more when it leaves much room, ¾ when only that fits. Null when nothing does. With numbers missing, one. */
    private fun servings(recipe: RecipeSummary, room: MealRoom): Double? {
        val kcal = recipe.kcalPerServing?.takeIf { it > 0 } ?: return 1.0
        val max = room.kcalMax ?: return 1.0
        return when {
            kcal > max -> SMALLER.takeIf { kcal * it <= max }
            kcal >= max * ENOUGH || !exact(recipe) -> 1.0
            else -> LARGER.firstOrNull { kcal * it <= max } ?: 1.0
        }
    }

    private fun room(recipe: RecipeSummary, servings: Double, spot: MealSpot): Double {
        val max = spot.room.kcalMax
        val least = spot.room.proteinMinG?.takeIf { it > 0 }
        val kcal = recipe.kcalPerServing
        if (max == null && least == null) return 0.0
        val close = if (max == null || max <= 0) 0.0 else kcal?.let { RankWeights.FITS_KCAL * (it * servings / max).coerceAtMost(1.0) } ?: 0.0
        val protein = least?.let { RankWeights.PROTEIN * ((recipe.proteinGPerServing ?: 0.0) * servings / it).coerceAtMost(1.0) } ?: 0.0
        return close + protein + if (kcal == null || !exact(recipe)) RankWeights.NO_NUMBERS else 0.0
    }

    private fun unwanted(candidate: PlanRecipe): Boolean {
        val groups = candidate.traits.groups
        return candidate.recipe.rating == Rating.NOT_AGAIN ||
            profile.disliked.any { (_, term) -> candidate.traits.lines.any(term::isIn) } ||
            profile.kindOf(TasteSubject.CUISINE, groups.cuisine.name) == TasteKind.DISLIKE ||
            profile.kindOf(TasteSubject.TYPE, groups.type.name) == TasteKind.DISLIKE
    }

    private fun taste(candidate: PlanRecipe): Double {
        val lines = candidate.traits.lines
        val rating = when (candidate.recipe.rating) {
            Rating.LOVED -> RankWeights.LOVED
            Rating.LIKED -> RankWeights.LIKED
            Rating.NOT_AGAIN -> RankWeights.NOT_AGAIN
            null -> 0.0
        }
        val likes = profile.liked.count { (_, term) -> lines.any(term::isIn) }.coerceAtMost(MOST_LIKES) * RankWeights.LIKE
        val dislikes = profile.disliked.count { (_, term) -> lines.any(term::isIn) } * RankWeights.DISLIKE
        val groups = candidate.traits.groups
        val kinds = listOfNotNull(profile.kindOf(TasteSubject.CUISINE, groups.cuisine.name), profile.kindOf(TasteSubject.TYPE, groups.type.name))
            .sumOf { if (it == TasteKind.LIKE) RankWeights.LIKE else RankWeights.DISLIKE }
        val skipped = if ((profile.skips[candidate.recipe.id] ?: 0) >= RankWeights.SKIPS) RankWeights.SKIPPED_OFTEN else 0.0
        return rating + likes + dislikes + kinds + skipped + if (candidate.recipe.totalMin == null) RankWeights.NO_TIME else 0.0
    }

    private fun recent(recipe: RecipeSummary, spot: MealSpot): Double {
        val days = spot.lastOn[recipe.id]?.let { abs(ChronoUnit.DAYS.between(it, spot.date)) }
        val eaten = when {
            days == null || days >= 2 * PlanMath.DAYS_IN_WEEK -> 0.0
            days >= PlanMath.DAYS_IN_WEEK -> RankWeights.LAST_WEEK
            else -> RankWeights.THIS_WEEK
        }
        val swapped = profile.swappedAt[recipe.id]?.let { now - it < WEEK_MS } ?: false
        return eaten + if (swapped) RankWeights.JUST_SWAPPED else 0.0
    }

    /** Different from the rest of the week, but not in what there is to buy. */
    private fun week(candidate: PlanRecipe, spot: MealSpot): Double {
        val traits = candidate.traits
        val others = spot.others.filter { it.recipe.id != candidate.recipe.id }.map { it.traits }
        val cuisine = if (traits.groups.cuisine == CuisineGroup.OTHER) 0 else others.count { it.groups.cuisine == traits.groups.cuisine }
        val main = if (traits.main == null) 0 else others.count { it.main == traits.main }
        val bought = others.flatMapTo(HashSet()) { it.words }
        val shared = if (traits.words.isEmpty()) 0.0 else traits.words.count { it in bought }.toDouble() / traits.words.size
        return cuisine * RankWeights.SAME_CUISINE + main * RankWeights.SAME_MAIN + shared * RankWeights.SHARED
    }

    private fun focus(candidate: PlanRecipe): Double {
        val recipe = candidate.recipe
        val kcal = recipe.kcalPerServing?.takeIf { it > 0 }
        val share = when (profile.focus) {
            null -> 0.0
            DietFocus.HIGH_PROTEIN -> if (kcal == null) 0.0 else (recipe.proteinGPerServing ?: 0.0) * KCAL_PER_G / kcal / MUCH_PROTEIN
            DietFocus.LOWER_CARB -> if (kcal == null) 0.0 else 1 - (recipe.carbsGPerServing ?: (kcal / KCAL_PER_G)) * KCAL_PER_G / kcal / MUCH_CARB
            DietFocus.HIGH_FIBER -> FocusWords.fiber(candidate.traits.lines)
            DietFocus.MEDITERRANEAN -> FocusWords.mediterranean(candidate.traits)
        }
        return share.coerceIn(0.0, 1.0) * RankWeights.FOCUS
    }

    companion object {
        private val WEEKEND = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
        private const val SMALLER = 0.75
        private val LARGER = listOf(1.5, 1.25)

        /** One serving that uses this much of the room is enough. */
        private const val ENOUGH = 0.7
        private const val MOST_LIKES = 2
        private const val KCAL_PER_G = 4.0

        /** Shares of a recipe's calories that count in full for a focus. */
        private const val MUCH_PROTEIN = 0.35
        private const val MUCH_CARB = 0.6
        private const val WEEK_MS = 7L * 24 * 60 * 60 * 1000
    }
}
