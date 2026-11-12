package app.forkbook.core.domain.ingredient

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PastedIngredientsTest {

    @Test fun bulletsNumbersAndBlankLinesGo() {
        val lines = PastedIngredients.read("• 2 cups flour\n- 1 tsp salt\n\n3. 2 eggs\n▢ 1 cup milk\n  ")
        assertThat(lines.map { it.text }).containsExactly("2 cups flour", "1 tsp salt", "2 eggs", "1 cup milk").inOrder()
        assertThat(lines.none { it.heading || it.ambiguous }).isTrue()
    }

    @Test fun headingsBecomeGroupsAndTheListsTitleGoes() {
        val lines = PastedIngredients.read("Ingredients:\nFor the sauce:\n1 can tomatoes\nPARA A MASSA\n500 g de farinha\nIngredientes")
        assertThat(lines.map { it.text to it.heading })
            .containsExactly("For the sauce" to true, "1 can tomatoes" to false, "PARA A MASSA" to true, "500 g de farinha" to false).inOrder()
    }

    @Test fun anAmountWithAPointIsntAListNumber() {
        assertThat(PastedIngredients.read("1.5 cups water").single().text).isEqualTo("1.5 cups water")
    }

    @Test fun linesTheRulesArentSureOfAreMarked() {
        val lines = PastedIngredients.read("2 x 3 cups of flour and sugar and butter and milk and eggs mixed\n2 cloves garlic")
        assertThat(lines.map { it.ambiguous }).containsExactly(true, false).inOrder()
    }

    @Test fun aFixedLineIsReadAgain() {
        assertThat(PastedIngredients.reread("2 cups flour").ambiguous).isFalse()
        assertThat(PastedIngredients.reread("2 cups flour").heading).isFalse()
    }
}
