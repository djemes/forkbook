package app.forkbook.core.domain.shopping

import app.forkbook.core.domain.ingredient.IngredientLineParser
import app.forkbook.core.domain.ingredient.IngredientSplitter
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.MatchStatus
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ShoppingTest {

    private fun line(text: String): Ingredient {
        val p = IngredientLineParser.parse(text)
        return Ingredient(id = text, originalText = text, isOptional = p.isOptional, notCounted = p.notCounted)
    }

    private fun parts(text: String) = Ingredient(id = text, originalText = text).withParts(IngredientSplitter.split(text).toParts())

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

    @Test fun linesInPartsToo() {
        assertThat(Shopping.startsTicked(parts("Salt, to taste"))).isFalse()
        assertThat(Shopping.startsTicked(parts("1 dash hot sauce"))).isFalse()
        assertThat(Shopping.startsTicked(parts("3–4 cloves garlic"))).isTrue()
    }

    @Test fun staplesSetToHideStartUnticked() {
        val hidden = listOf("salt", "pepper", "flour", "oil")
        assertThat(Shopping.startsTicked(parts("1 tsp kosher salt"), hidden)).isFalse()
        assertThat(Shopping.startsTicked(parts("2 cups all-purpose flour"), hidden)).isFalse()
        assertThat(Shopping.startsTicked(parts("1 red bell pepper"), hidden)).isTrue()
        assertThat(Shopping.startsTicked(parts("2 tbsp olive oil"), hidden)).isTrue()
    }

    @Test fun scaleIsServingsOverTheRecipesOwn() {
        assertThat(Shopping.scale(6.0, 4.0)).isEqualTo(1.5)
        assertThat(Shopping.scale(4.0, 4.0)).isEqualTo(1.0)
        assertThat(Shopping.scale(2.0, 0.0)).isEqualTo(1.0)
    }
}
