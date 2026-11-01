package app.forkbook.core.domain.ingredient

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class IngredientNamesTest {
    @Test fun normalize() {
        assertThat(IngredientNames.normalize("Roma Tomatoes")).isEqualTo("roma tomato")
        assertThat(IngredientNames.normalize("Eggs")).isEqualTo("egg")
        assertThat(IngredientNames.normalize("  All-Purpose   Flour ")).isEqualTo("all-purpose flour")
        assertThat(IngredientNames.normalize("confectioners' sugar")).isEqualTo("confectioners' sugar")
        assertThat(IngredientNames.normalize("2% milk")).isEqualTo("2% milk")
        assertThat(IngredientNames.normalize("onion (yellow)")).isEqualTo("onion")
        assertThat(IngredientNames.normalize("Jalapeño")).isEqualTo("jalapeño")
    }

    @Test fun singular() {
        mapOf(
            "tomatoes" to "tomato", "potatoes" to "potato", "berries" to "berry", "leaves" to "leaf", "radishes" to "radish",
            "peaches" to "peach", "cloves" to "clove", "olives" to "olive", "onions" to "onion", "molasses" to "molasses",
            "hummus" to "hummus", "asparagus" to "asparagus", "couscous" to "couscous", "glass" to "glass", "eggs" to "egg",
            "chilies" to "chily", "anchovies" to "anchovy", "boxes" to "box", "oats" to "oat", "peas" to "pea", "lentils" to "lentil",
        ).forEach { (plural, one) -> assertThat(IngredientNames.singular(plural)).isEqualTo(one) }
    }

    @Test fun lookupKeysGoFromSpecificToGeneral() {
        assertThat(IngredientNames.lookupKeys("Fresh Basil Leaves")).containsExactly("fresh basil leaf", "basil leaf").inOrder()
        assertThat(IngredientNames.lookupKeys("smoked sweet paprika")).containsExactly("smoked sweet paprika", "sweet paprika").inOrder()
        assertThat(IngredientNames.lookupKeys("")).isEmpty()
    }

    @Test fun searchWordsDropFillers() {
        assertThat(IngredientNames.searchWords("boneless skinless chicken thighs")).containsExactly("boneless", "skinless", "chicken", "thigh").inOrder()
        assertThat(IngredientNames.searchWords("fresh basil")).containsExactly("basil")
        assertThat(IngredientNames.headWord("red bell peppers")).isEqualTo("pepper")
    }
}
