package app.forkbook.core.domain.taste

import app.forkbook.core.model.DietFocus
import app.forkbook.core.model.DietRule
import app.forkbook.core.model.Equipment
import app.forkbook.core.model.FoodGroup
import app.forkbook.core.model.TasteKind
import app.forkbook.core.model.TasteRule
import app.forkbook.core.model.TasteState
import app.forkbook.core.model.TasteSubject

/** Something "Leave out" found in a recipe: the user's food and the ingredient it's in. */
data class FoundFood(val rule: TasteRule, val ingredient: String)

/**
 * A recipe against the user's diet style and "Never use" foods (PLAN-15, PLAN-16). Only what the word lists can read is
 * checked, and [unread] names the rest: nothing here ever says a recipe is free of something.
 */
data class RecipeCheck(
    /** The diet style the recipe breaks, with the ingredients that do. */
    val breaks: DietRule? = null,
    val against: List<String> = emptyList(),
    val never: List<FoundFood> = emptyList(),
    /** Ingredients no word list knows, or that only their label could answer for. */
    val unread: List<String> = emptyList(),
) {
    /** Never suggested. */
    val isOut: Boolean get() = breaks != null || never.isNotEmpty()
}

/** Everything that steers a suggestion, as the user set it. */
data class TasteProfile(
    val rules: List<TasteRule> = emptyList(),
    val diet: DietRule? = null,
    val focus: DietFocus? = null,
    /** What the kitchen doesn't have. */
    val missing: Set<Equipment> = emptySet(),
    val weekdayMinutes: Int? = null,
    val weekendMinutes: Int? = null,
    /** How often each recipe was skipped, by its ID. */
    val skips: Map<String, Int> = emptyMap(),
    /** When each recipe was last swapped out, by its ID: epoch milliseconds. */
    val swappedAt: Map<String, Long> = emptyMap(),
) {
    private val active = rules.filter { it.state == TasteState.ACTIVE }
    private val foods = active.filter { it.subject == TasteSubject.FOOD }.map { it to FoodTerm.of(it) }

    internal val never = foods.filter { it.first.kind == TasteKind.NEVER }
    internal val disliked = foods.filter { it.first.kind == TasteKind.DISLIKE }
    internal val liked = foods.filter { it.first.kind == TasteKind.LIKE }

    /** Likes and dislikes of a cuisine or a type, by its stored name. */
    internal fun kindOf(subject: TasteSubject, value: String): TasteKind? = active.firstOrNull { it.subject == subject && it.value == value }?.kind

    /** Something a recipe is checked against, so its page has something to say. */
    val checks: Boolean get() = diet != null || never.isNotEmpty()

    val neverUse: List<TasteRule> get() = never.map { it.first }
}

object DietRules {
    private val MEATS = setOf(FoodGroup.POULTRY, FoodGroup.BEEF, FoodGroup.PORK, FoodGroup.LAMB, FoodGroup.OTHER_MEAT, FoodGroup.GELATIN)
    private val SEA = setOf(FoodGroup.FISH, FoodGroup.SHELLFISH)

    /** What each style leaves out. */
    fun leavesOut(rule: DietRule): Set<FoodGroup> = when (rule) {
        DietRule.PESCATARIAN -> MEATS
        DietRule.VEGETARIAN -> MEATS + SEA
        DietRule.VEGAN -> MEATS + SEA + setOf(FoodGroup.MILK, FoodGroup.EGGS, FoodGroup.HONEY)
    }

    /** An optional ingredient can't break a diet style, since it can be left out; a "Never use" food counts wherever it's mentioned. */
    fun check(traits: RecipeTraits, profile: TasteProfile): RecipeCheck {
        val out = profile.diet?.let(::leavesOut).orEmpty()
        val against = traits.lines.filter { line -> !line.optional && line.groups.any { it in out } }.map { it.name }
        return RecipeCheck(
            breaks = profile.diet.takeIf { against.isNotEmpty() },
            against = against.distinct(),
            never = profile.never.mapNotNull { (rule, term) -> traits.lines.firstOrNull { term.isAnywhereIn(it) }?.let { FoundFood(rule, it.name) } },
            unread = if (profile.checks) traits.lines.filterNot { it.known }.map { it.name }.distinct() else emptyList(),
        )
    }
}
