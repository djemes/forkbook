package app.forkbook.core.domain.shopping

import app.forkbook.core.model.Aisle
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class AislesTest {

    private fun assertAisle(aisle: Aisle, vararg lines: String) = lines.forEach {
        assertWithMessage(it).that(Aisles.guess(it)).isEqualTo(aisle)
    }

    @Test fun commonFoodsLandInTheirAisle() {
        assertAisle(Aisle.PRODUCE, "2 onions, diced", "3 cloves garlic", "Fresh coriander", "1 red bell pepper", "2 limes", "200 g mushrooms", "1 eggplant")
        assertAisle(Aisle.MEAT_FISH, "500 g chicken thighs, skinless", "200 g bacon", "2 salmon fillets", "300 g ground beef")
        assertAisle(Aisle.DAIRY_EGGS, "Milk", "2 tbsp butter", "100 g feta", "3 large eggs", "200 ml double cream", "Unsalted butter")
        assertAisle(Aisle.BAKERY, "Bread", "4 tortillas", "1 baguette")
        assertAisle(Aisle.PANTRY, "1 cup basmati rice", "150 g egg noodles", "2 l chicken stock", "400 ml coconut milk", "2 tbsp olive oil", "1 can chickpeas")
        assertAisle(Aisle.SPICES, "Salt, to taste", "1 tsp ground cumin", "1 bay leaf", "1/2 tsp black pepper", "1 tsp garlic powder")
        assertAisle(Aisle.FROZEN, "200 g frozen peas", "Vanilla ice cream")
        assertAisle(Aisle.DRINKS, "Coffee beans", "1 bottle white wine")
        assertAisle(Aisle.HOUSEHOLD, "Paper towels", "Aluminum foil", "1 roll parchment paper", "Dish soap", "Trash bags")
        assertAisle(Aisle.OTHER, "Something else")
    }

    @Test fun aCanIsWithTheCannedGoodsUnlessItIsADrink() {
        assertAisle(Aisle.PANTRY, "1 can corn", "2 cans tuna", "1 (14 oz) can diced tomatoes")
        assertAisle(Aisle.DRINKS, "1 can beer")
    }

    @Test fun portugueseFoodsToo() {
        assertAisle(Aisle.PRODUCE, "2 cebolas picadas", "1 pimentão vermelho", "Salsinha a gosto")
        assertAisle(Aisle.MEAT_FISH, "500 g de peito de frango", "300 g de carne moída", "Linguiça calabresa")
        assertAisle(Aisle.DAIRY_EGGS, "1 litro de leite", "3 ovos", "Queijo parmesão ralado", "1 caixa de creme de leite")
        assertAisle(Aisle.PANTRY, "2 xícaras de farinha de trigo", "1 lata de milho", "Azeite", "Leite de coco")
        assertAisle(Aisle.SPICES, "Sal a gosto", "Pimenta-do-reino", "1 colher de chá de cominho")
        assertAisle(Aisle.BAKERY, "Pão francês")
        assertAisle(Aisle.HOUSEHOLD, "Papel-toalha", "Papel alumínio", "Detergente", "Água sanitária", "Sacos de lixo")
        assertAisle(Aisle.PANTRY, "100 g de coco ralado")
    }

    @Test fun theKeyIgnoresAmountsCaseAccentsAndPlurals() {
        assertThat(Aisles.key("400 ml Coconut Milk")).isEqualTo(Aisles.key("coconut milk"))
        assertThat(Aisles.key("2 onions")).isEqualTo(Aisles.key("1 onion"))
        assertThat(Aisles.key("Limões")).isEqualTo(Aisles.key("limoes"))
    }
}
