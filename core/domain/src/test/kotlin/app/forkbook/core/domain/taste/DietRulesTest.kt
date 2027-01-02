package app.forkbook.core.domain.taste

import app.forkbook.core.model.DietRule
import app.forkbook.core.model.Equipment
import app.forkbook.core.model.FoodGroup
import app.forkbook.core.model.RecipeGroups
import app.forkbook.core.model.TasteKind
import app.forkbook.core.model.TasteRule
import app.forkbook.core.model.TasteState
import app.forkbook.core.model.TasteSubject
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DietRulesTest {
    private fun traits(vararg names: String, title: String = "Dinner", steps: List<String> = emptyList()) =
        RecipeTraits.of(title, names.map { IngredientText(it) }, steps, RecipeGroups())

    private fun rule(kind: TasteKind, value: String) = TasteRule(kind, TasteSubject.FOOD, value)

    @Test fun `each style leaves out its foods`() {
        val cheese = traits("pasta", "parmesan", "basil")
        val fish = traits("cod", "lemon")
        val veg = traits("chickpeas", "coconut milk", "rice")
        fun breaks(t: RecipeTraits, diet: DietRule) = DietRules.check(t, TasteProfile(diet = diet)).breaks != null
        assertThat(listOf(cheese, fish, veg).map { breaks(it, DietRule.VEGETARIAN) }).containsExactly(false, true, false).inOrder()
        assertThat(listOf(cheese, fish, veg).map { breaks(it, DietRule.VEGAN) }).containsExactly(true, true, false).inOrder()
        assertThat(listOf(cheese, fish, veg).map { breaks(it, DietRule.PESCATARIAN) }).containsExactly(false, false, false).inOrder()
        assertThat(DietRules.check(fish, TasteProfile(diet = DietRule.VEGAN)).against).containsExactly("cod")
    }

    @Test fun `an optional ingredient doesn't break a style, but never use finds it`() {
        val traits = RecipeTraits.of("Salad", listOf(IngredientText("lettuce"), IngredientText("bacon", optional = true)), emptyList(), RecipeGroups())
        val check = DietRules.check(traits, TasteProfile(listOf(rule(TasteKind.NEVER, "#PORK")), DietRule.VEGETARIAN))
        assertThat(check.breaks).isNull()
        assertThat(check.never.single().ingredient).isEqualTo("bacon")
        assertThat(check.isOut).isTrue()
    }

    @Test fun `what can't be read is named, and only when something is checked`() {
        val traits = traits("chicken", "red curry paste", "rice")
        assertThat(DietRules.check(traits, TasteProfile()).unread).isEmpty()
        val check = DietRules.check(traits, TasteProfile(listOf(rule(TasteKind.NEVER, "#SHELLFISH"))))
        assertThat(check.unread).containsExactly("red curry paste")
        assertThat(check.isOut).isFalse()
    }

    @Test fun `a disliked food and one not answered yet don't rule a recipe out`() {
        val rules = listOf(rule(TasteKind.DISLIKE, "rice"), rule(TasteKind.NEVER, "chicken").copy(state = TasteState.SUGGESTED))
        assertThat(DietRules.check(traits("chicken", "rice"), TasteProfile(rules)).isOut).isFalse()
    }

    @Test fun `a recipe knows its main protein and what it needs`() {
        assertThat(traits("fish sauce", "beef chuck", "beef broth").main).isEqualTo(FoodGroup.BEEF)
        assertThat(traits("black beans", "ground turkey", title = "Turkey chili").main).isEqualTo(FoodGroup.POULTRY)
        assertThat(traits("flour", "sugar").main).isNull()
        fun needs(vararg steps: String) = traits("salt", steps = steps.toList()).needs
        assertThat(needs("Preheat the oven to 400 °F.", "Blend in a food processor.")).containsExactly(Equipment.OVEN, Equipment.BLENDER)
        assertThat(needs("Cook in the oven or an air fryer.")).isEmpty()
        assertThat(needs("Brown the meat in a Dutch oven.")).isEmpty()
        assertThat(needs("Leve ao forno por 30 minutos.", "Cozinhe na panela de pressão.")).containsExactly(Equipment.OVEN, Equipment.PRESSURE_COOKER)
    }

    @Test fun `three swaps of a food ask about it once`() {
        val fish = listOf("salmon", "cod", "tuna")
        val asked = TasteLearner.suggestions(fish, emptyList()).single()
        assertThat(asked.foodGroup).isEqualTo(FoodGroup.FISH)
        assertThat(asked.evidence).isEqualTo(3)
        assertThat(asked.state).isEqualTo(TasteState.SUGGESTED)
        assertThat(TasteLearner.suggestions(fish.take(2), emptyList())).isEmpty()
        // Answered No, or settled by hand: not asked again.
        assertThat(TasteLearner.suggestions(fish, listOf(asked.copy(state = TasteState.DISMISSED)))).isEmpty()
        assertThat(TasteLearner.suggestions(fish, listOf(rule(TasteKind.NEVER, "#FISH")))).isEmpty()
        // The same salmon three times asks about fish, not about both.
        assertThat(TasteLearner.suggestions(List(3) { "salmon" }, emptyList()).map { it.value }).containsExactly("#FISH")
        assertThat(TasteLearner.suggestions(List(3) { "Cilantro" }, emptyList()).map { it.value }).containsExactly("Cilantro")
        assertThat(TasteLearner.suggestions(List(3) { "cilantro" }, listOf(rule(TasteKind.DISLIKE, "coentro")))).isEmpty()
    }
}
