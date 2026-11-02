package app.forkbook.core.domain.shopping

import app.forkbook.core.domain.ingredient.IngredientLineParser
import app.forkbook.core.model.Aisle
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.MatchStatus
import app.forkbook.core.model.ShoppingItem
import app.forkbook.core.model.ShoppingView
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ShoppingTest {

    private fun line(text: String): Ingredient {
        val p = IngredientLineParser.parse(text)
        return Ingredient(id = text, originalText = text, isOptional = p.isOptional, notCounted = p.notCounted)
    }

    @Test fun whatMostKitchensHaveStartsUnticked() {
        assertThat(Shopping.startsTicked(line("2 onions, diced"))).isTrue()
        assertThat(Shopping.startsTicked(line("500 g chicken thighs"))).isTrue()
        assertThat(Shopping.startsTicked(line("1 l chicken stock"))).isTrue()
        assertThat(Shopping.startsTicked(line("Salt, to taste"))).isFalse()
        assertThat(Shopping.startsTicked(line("a pinch of nutmeg"))).isFalse()
        assertThat(Shopping.startsTicked(line("Optional: chili flakes"))).isFalse()
        assertThat(Shopping.startsTicked(line("500 ml water"))).isFalse()
        assertThat(Shopping.startsTicked(line("2 cups warm water"))).isFalse()
        assertThat(Shopping.startsTicked(line("1 l água"))).isFalse()
        assertThat(Shopping.startsTicked(line("500 ml sparkling water"))).isTrue()
        assertThat(Shopping.startsTicked(Ingredient(id = "x", originalText = "1 bay leaf", matchStatus = MatchStatus.NOT_COUNTED))).isFalse()
    }

    @Test fun scaleIsServingsOverTheRecipesOwn() {
        assertThat(Shopping.scale(6.0, 4.0)).isEqualTo(1.5)
        assertThat(Shopping.scale(4.0, 4.0)).isEqualTo(1.0)
        assertThat(Shopping.scale(2.0, 0.0)).isEqualTo(1.0)
    }

    private val items = listOf(
        ShoppingItem("a", "2 onions", recipeId = "soup", recipeTitle = "Soup", position = 1),
        ShoppingItem("b", "Milk", position = 2),
        ShoppingItem("c", "1 cup rice", recipeId = "curry", recipeTitle = "Curry", position = 3),
        ShoppingItem("d", "1 carrot", recipeId = "soup", recipeTitle = "Soup", position = 4),
        ShoppingItem("e", "Bread", position = 5),
        ShoppingItem("f", "400 ml coconut milk", recipeId = "curry", recipeTitle = "Curry", position = 6),
    )

    @Test fun byRecipeFollowsTheOrderAddedAndKeepsARecipeTogether() {
        val groups = Shopping.groups(items.shuffled(), ShoppingView.BY_RECIPE)
        assertThat(groups.map { it.heading }).containsExactly(
            ShoppingHeading.Recipe("Soup"), ShoppingHeading.Typed, ShoppingHeading.Recipe("Curry"),
        ).inOrder()
        assertThat(groups[0].items.map { it.id }).containsExactly("a", "d").inOrder()
        assertThat(groups[1].items.map { it.id }).containsExactly("b", "e").inOrder()
    }

    @Test fun aDeletedRecipesItemsKeepTheirHeading() {
        val groups = Shopping.groups(listOf(ShoppingItem("a", "2 onions", recipeId = null, recipeTitle = "Soup", position = 1)))
        assertThat(groups.single().heading).isEqualTo(ShoppingHeading.Recipe("Soup"))
    }

    @Test fun byAisleGoesInATripsOrder() {
        val groups = Shopping.groups(items, ShoppingView.BY_AISLE)
        assertThat(groups.map { (it.heading as ShoppingHeading.InAisle).aisle })
            .containsExactly(Aisle.PRODUCE, Aisle.DAIRY_EGGS, Aisle.BAKERY, Aisle.PANTRY).inOrder()
        assertThat(groups[0].items.map { it.id }).containsExactly("a", "d").inOrder()
        assertThat(groups[3].items.map { it.id }).containsExactly("c", "f").inOrder()
    }

    @Test fun aMovedFoodGoesWhereTheUserPutItEveryTime() {
        val remembered = mapOf(Aisles.key("400 ml coconut milk") to Aisle.DRINKS)
        val groups = Shopping.groups(items + ShoppingItem("g", "Coconut milk", position = 7), ShoppingView.BY_AISLE, remembered)
        val drinks = groups.single { it.heading == ShoppingHeading.InAisle(Aisle.DRINKS) }
        assertThat(drinks.items.map { it.id }).containsExactly("f", "g").inOrder()
    }

    @Test fun aToZSortsByTheFoodNotTheAmount() {
        val group = Shopping.groups(items, ShoppingView.A_TO_Z).single()
        assertThat(group.heading).isNull()
        assertThat(group.items.map { it.id }).containsExactly("e", "d", "f", "b", "a", "c").inOrder()
    }

    @Test fun orderAddedIsOldestFirst() {
        assertThat(Shopping.groups(items.reversed(), ShoppingView.ORDER_ADDED).single().items.map { it.id })
            .containsExactly("a", "b", "c", "d", "e", "f").inOrder()
    }
}
