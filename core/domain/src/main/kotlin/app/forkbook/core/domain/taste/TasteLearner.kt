package app.forkbook.core.domain.taste

import app.forkbook.core.domain.PhraseBook
import app.forkbook.core.model.FoodGroup
import app.forkbook.core.model.TasteKind
import app.forkbook.core.model.TasteOrigin
import app.forkbook.core.model.TasteRule
import app.forkbook.core.model.TasteState
import app.forkbook.core.model.TasteSubject

/**
 * Notices what the user keeps swapping out (PLAN-19): plain counting, and only of swaps where they said which ingredient
 * they don't like. What it notices is a question, never a rule: it counts for nothing until they say yes.
 */
object TasteLearner {
    /** Said of the same food, or the same kind of food, this often, it's worth asking. */
    const val OFTEN = 3

    /** Kinds of food it can ask about: the ones people name. */
    private val KINDS = listOf(
        FoodGroup.FISH, FoodGroup.SHELLFISH, FoodGroup.POULTRY, FoodGroup.BEEF, FoodGroup.PORK, FoodGroup.LAMB, FoodGroup.EGGS, FoodGroup.BEANS, FoodGroup.MILK,
        FoodGroup.TREE_NUTS, FoodGroup.PEANUTS, FoodGroup.SOY,
    )

    /**
     * The questions to ask now, from [disliked], the ingredient named in each swap. One that's answered, or that the user
     * settled themself in [rules], isn't asked; neither is a food whose whole kind is being asked about.
     */
    fun suggestions(disliked: List<String>, rules: List<TasteRule>): List<TasteRule> {
        val settled = rules.filter { it.state != TasteState.SUGGESTED }
        val lines = disliked.map { FoodReader.read(it) }
        val kinds = KINDS.mapNotNull { kind -> lines.count { kind in it.mainGroups }.takeIf { it >= OFTEN }?.let { question(TasteRule.groupValue(kind), it) } }
        val foods = disliked.filter { key(it).isNotEmpty() }.groupBy { key(it) }.values.filter { it.size >= OFTEN }
            .filter { said -> FoodReader.read(said.last()).mainGroups.none { group -> kinds.any { it.foodGroup == group } } }
            .map { said -> question(said.last().trim(), said.size) }
        return (kinds + foods).filter { asked -> settled.none { it.id == asked.id || covers(it, asked) } }
    }

    /** "fish" is settled already, so salmon isn't asked about. */
    private fun covers(rule: TasteRule, asked: TasteRule): Boolean {
        if (rule.subject != TasteSubject.FOOD || rule.kind == TasteKind.LIKE) return false
        val food = asked.foodGroup?.let { return rule.foodGroup == it } ?: asked.value
        return FoodTerm.of(rule).isIn(FoodReader.read(food))
    }

    private fun question(value: String, count: Int) = TasteRule(TasteKind.DISLIKE, TasteSubject.FOOD, value, TasteOrigin.LEARNED, TasteState.SUGGESTED, count)

    private fun key(food: String): String = PhraseBook.words(food).joinToString(" ")
}
