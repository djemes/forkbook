package app.forkbook.core.domain.shopping

import app.forkbook.core.domain.ingredient.IngredientLineParser
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.MatchStatus
import app.forkbook.core.model.ShoppingItem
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
        assertThat(Shopping.startsTicked(line("Salt, to taste"))).isFalse()
        assertThat(Shopping.startsTicked(line("a pinch of nutmeg"))).isFalse()
        assertThat(Shopping.startsTicked(line("Optional: chili flakes"))).isFalse()
        assertThat(Shopping.startsTicked(Ingredient(id = "x", originalText = "1 bay leaf", matchStatus = MatchStatus.NOT_COUNTED))).isFalse()
    }

    @Test fun scaleIsServingsOverTheRecipesOwn() {
        assertThat(Shopping.scale(6.0, 4.0)).isEqualTo(1.5)
        assertThat(Shopping.scale(4.0, 4.0)).isEqualTo(1.0)
        assertThat(Shopping.scale(2.0, 0.0)).isEqualTo(1.0)
    }

    @Test fun groupsFollowTheOrderAddedAndKeepARecipeTogether() {
        val items = listOf(
            ShoppingItem("a", "2 onions", recipeId = "soup", recipeTitle = "Soup", position = 1),
            ShoppingItem("b", "Milk", position = 2),
            ShoppingItem("c", "Rice", recipeId = "curry", recipeTitle = "Curry", position = 3),
            ShoppingItem("d", "1 carrot", recipeId = "soup", recipeTitle = "Soup", position = 4),
            ShoppingItem("e", "Bread", position = 5),
        )
        val groups = Shopping.groups(items.shuffled())
        assertThat(groups.map { it.title }).containsExactly("Soup", null, "Curry").inOrder()
        assertThat(groups[0].items.map { it.id }).containsExactly("a", "d").inOrder()
        assertThat(groups[1].items.map { it.id }).containsExactly("b", "e").inOrder()
    }

    @Test fun aDeletedRecipesItemsKeepTheirHeading() {
        val groups = Shopping.groups(listOf(ShoppingItem("a", "2 onions", recipeId = null, recipeTitle = "Soup", position = 1)))
        assertThat(groups.single().title).isEqualTo("Soup")
    }
}
