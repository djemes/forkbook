package app.forkbook.core.domain.taste

import app.forkbook.core.model.FoodGroup
import app.forkbook.core.model.FoodGroup.BEANS
import app.forkbook.core.model.FoodGroup.BEEF
import app.forkbook.core.model.FoodGroup.EGGS
import app.forkbook.core.model.FoodGroup.FISH
import app.forkbook.core.model.FoodGroup.HONEY
import app.forkbook.core.model.FoodGroup.MILK
import app.forkbook.core.model.FoodGroup.OTHER_MEAT
import app.forkbook.core.model.FoodGroup.PEANUTS
import app.forkbook.core.model.FoodGroup.PORK
import app.forkbook.core.model.FoodGroup.POULTRY
import app.forkbook.core.model.FoodGroup.SESAME
import app.forkbook.core.model.FoodGroup.SHELLFISH
import app.forkbook.core.model.FoodGroup.SOY
import app.forkbook.core.model.FoodGroup.TREE_NUTS
import app.forkbook.core.model.FoodGroup.WHEAT
import app.forkbook.core.model.TasteKind
import app.forkbook.core.model.TasteRule
import app.forkbook.core.model.TasteSubject
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class FoodReaderTest {
    private fun groups(text: String) = FoodReader.read(text).groups

    @Test fun `each name gives its kinds of food`() {
        val expected: Map<String, Set<FoodGroup>> = mapOf(
            "unsalted butter" to setOf(MILK), "creamy peanut butter" to setOf(PEANUTS), "butternut squash" to emptySet(), "coconut milk" to emptySet(),
            "almond milk" to setOf(TREE_NUTS), "soy milk" to setOf(SOY), "buttermilk" to setOf(MILK), "cream of tartar" to emptySet(), "lactose-free milk" to setOf(MILK),
            "large eggs" to setOf(EGGS), "eggplant" to emptySet(), "mayonnaise" to setOf(EGGS), "vegan mayo" to emptySet(), "egg noodles" to setOf(EGGS, WHEAT),
            "salmon fillets" to setOf(FISH), "fish sauce" to setOf(FISH), "Worcestershire sauce" to setOf(FISH), "oyster mushrooms" to emptySet(), "oysters" to setOf(SHELLFISH),
            "anchovies" to setOf(FISH), "raw shrimp" to setOf(SHELLFISH), "nutmeg" to emptySet(), "chopped walnuts" to setOf(TREE_NUTS), "water chestnuts" to emptySet(),
            "all-purpose flour" to setOf(WHEAT), "rice flour" to emptySet(), "almond flour" to setOf(TREE_NUTS), "gluten-free flour" to emptySet(),
            "soy sauce" to setOf(SOY, WHEAT), "tamari" to setOf(SOY), "tahini" to setOf(SESAME), "hummus" to setOf(SESAME, BEANS), "firm tofu" to setOf(SOY),
            "chicken thighs" to setOf(POULTRY), "turkey bacon" to setOf(POULTRY), "bacon" to setOf(PORK), "ground beef" to setOf(BEEF), "chicken broth" to setOf(POULTRY),
            "honey" to setOf(HONEY), "honeydew melon" to emptySet(), "green beans" to emptySet(), "black beans" to setOf(BEANS), "plant-based ground meat" to emptySet(),
            "butter or olive oil" to setOf(MILK), "veggie sausage or chicken sausage" to setOf(POULTRY), "corn tortillas" to emptySet(), "tortillas" to setOf(WHEAT),
            "manteiga sem sal" to setOf(MILK), "leite de coco" to emptySet(), "creme de leite" to setOf(MILK), "pasta de amendoim" to setOf(PEANUTS), "ovos" to setOf(EGGS),
            "peito de frango" to setOf(POULTRY), "linguiça calabresa" to setOf(PORK), "pimenta calabresa" to emptySet(),
            "carne moída" to setOf(BEEF), "camarões" to setOf(SHELLFISH),
            "farinha de trigo" to setOf(WHEAT), "farinha de mandioca" to emptySet(), "pão de queijo" to setOf(MILK, EGGS), "feijão-preto" to setOf(BEANS),
            "castanha-de-caju" to setOf(TREE_NUTS), "noz-moscada" to emptySet(), "molho inglês" to setOf(FISH), "gergelim" to setOf(SESAME), "carne de soja" to setOf(SOY),
            "pães" to setOf(WHEAT), "salmões" to setOf(FISH), "carne" to setOf(OTHER_MEAT),
        )
        expected.forEach { (name, kinds) -> assertWithMessage(name).that(groups(name)).isEqualTo(kinds) }
    }

    @Test fun `what only a label knows, or no list knows, isn't read`() {
        listOf("red curry paste", "chicken stock cube", "taco seasoning", "dressing", "molho", "caldo em cubo", "love", "Aunt Rita's mix", "").forEach {
            assertWithMessage(it).that(FoodReader.read(it).known).isFalse()
        }
        listOf("olive oil", "salt", "roma tomatoes", "soy sauce", "garlic cloves", "sal a gosto", "cebolas roxas", "açúcar mascavo", "bay leaves").forEach {
            assertWithMessage(it).that(FoodReader.read(it).known).isTrue()
        }
    }

    @Test fun `a sauce isn't what a recipe is about`() {
        assertThat(FoodReader.read("fish sauce").mainGroups).isEmpty()
        assertThat(FoodReader.read("cod").mainGroups).containsExactly(FISH)
    }

    @Test fun `never use looks at the whole line, a diet style at its name`() {
        val line = FoodReader.read("crunchy topping", "2 tbsp crunchy topping (peanuts work well)")
        assertThat(line.groups).isEmpty()
        assertThat(line.allGroups).containsExactly(PEANUTS)
        assertThat(FoodTerm.of(PEANUTS).isIn(line)).isFalse()
        assertThat(FoodTerm.of(PEANUTS).isAnywhereIn(line)).isTrue()
    }

    private fun finds(typed: String, name: String) = FoodTerm.typed(typed).isIn(FoodReader.read(name))

    @Test fun `typed foods find what they name in both languages`() {
        listOf(
            "cilantro" to "fresh coriander", "coentro" to "cilantro leaves", "Mushrooms" to "cogumelos", "olives" to "kalamata olives", "fish" to "salmon", "peixe" to "tuna",
            "nuts" to "cashews", "red meat" to "ground beef", "meat" to "chicken thighs", "salmon" to "salmon fillet", "tomatoes" to "cherry tomato", "butter" to "unsalted butter",
            "fennel" to "fennel bulb", "pimentão" to "red bell peppers", "coconut" to "coconut milk", "walnuts" to "chopped walnuts",
        ).forEach { (typed, name) -> assertWithMessage("$typed in $name").that(finds(typed, name)).isTrue() }
        listOf(
            "butter" to "peanut butter", "cream" to "coconut cream", "cheese" to "vegan cheese", "corn" to "peppercorns", "egg" to "eggplant", "nuts" to "nutmeg",
            "red meat" to "chicken", "fish" to "shrimp", "onion" to "garlic", "" to "salt",
        ).forEach { (typed, name) -> assertWithMessage("$typed in $name").that(finds(typed, name)).isFalse() }
    }

    @Test fun `a typed name of one kind is its quick pick`() {
        assertThat(FoodTerm.groupNamed("Peanuts")).isEqualTo(PEANUTS)
        assertThat(FoodTerm.groupNamed("leite")).isEqualTo(MILK)
        assertThat(FoodTerm.groupNamed("nuts")).isNull()
        assertThat(FoodTerm.groupNamed("cilantro")).isNull()
        val rule = TasteRule(TasteKind.NEVER, TasteSubject.FOOD, TasteRule.groupValue(SESAME))
        assertThat(rule.foodGroup).isEqualTo(SESAME)
        assertThat(FoodTerm.of(rule).isIn(FoodReader.read("tahini"))).isTrue()
    }
}
