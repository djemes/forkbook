package app.forkbook.core.domain.ingredient

import app.forkbook.core.model.Ingredient
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class HeadingLinesTest {

    @Test fun headingsByTheirWordsOrTheirLook() {
        listOf("Toppings", "For the sauce:", "Dressing:", "MASSA", "Para a cobertura", "Recheio", "The filling", "To serve", "Garnish").forEach {
            assertWithMessage(it).that(HeadingLines.looksLikeHeading(it)).isTrue()
        }
    }

    @Test fun ingredientsAreNotHeadings() {
        listOf(
            "2 cups flour", "Parsley", "salt, to taste", "Olive oil", "1 (14 oz) can tomatoes", "Sauce from 2 lemons",
            "Freshly grated parmesan cheese for serving at the table", "", "x", "250 g", "Step 1:",
        ).forEach {
            assertWithMessage(it).that(HeadingLines.looksLikeHeading(it)).isFalse()
        }
    }

    @Test fun theLabelLosesItsColon() {
        assertThat(HeadingLines.label("For the sauce: ")).isEqualTo("For the sauce")
    }

    private fun line(text: String, group: String? = null) = Ingredient(id = text, originalText = text, groupLabel = group)

    @Test fun aHeadingNeedsALineInItsGroupAfterIt() {
        val lines = listOf(line("200 g pasta"), line("Toppings"), line("50 g parmesan"), line("For the sauce:", "Sauce"), line("Garnish"))
        assertThat(HeadingLines.candidates(lines).map { it.originalText }).containsExactly("Toppings")
    }

    @Test fun makingASectionGroupsTheLinesAfterIt() {
        val lines = listOf(line("200 g pasta"), line("Toppings"), line("50 g parmesan"), line("Basil"), line("2 tbsp oil", "Dressing"), line("1 lemon", "Dressing"))
        val made = HeadingLines.makeSection(lines, "Toppings")
        assertThat(made.map { it.originalText }).containsExactly("200 g pasta", "50 g parmesan", "Basil", "2 tbsp oil", "1 lemon").inOrder()
        assertThat(made.map { it.groupLabel }).containsExactly(null, "Toppings", "Toppings", "Dressing", "Dressing").inOrder()
    }

    @Test fun aHeadingInsideAGroupStartsANewOneUntilThatGroupEnds() {
        val lines = listOf(line("1 egg", "Cake"), line("Frosting:", "Cake"), line("100 g butter", "Cake"), line("1 lemon"))
        val made = HeadingLines.makeSection(lines, "Frosting:")
        assertThat(made.map { it.groupLabel }).containsExactly("Cake", "Frosting", null).inOrder()
    }

    @Test fun anUnknownLineChangesNothing() {
        val lines = listOf(line("1 egg"))
        assertThat(HeadingLines.makeSection(lines, "nope")).isEqualTo(lines)
    }
}
