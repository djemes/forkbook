package app.forkbook.ui.nutrition

import app.forkbook.core.domain.nutrition.NutritionCalculator
import app.forkbook.core.model.Food
import app.forkbook.core.model.FoodSource
import app.forkbook.core.model.GramsSource
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.MatchStatus
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.NutrientValue
import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.Recipe
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class NutritionViewTest {
    private val rice = Food(FoodSource.USDA_BUNDLED, "1", "Rice, white, cooked", nutrientsPer100g = mapOf(NutrientKey.ENERGY_KCAL to 130.0))
    private val result = NutritionCalculator.calculate(emptyList(), servings = 1.0)

    private fun view(vararg ingredients: Ingredient, stated: String? = null) =
        NutritionView.build(Recipe(id = "r", title = "T", ingredients = ingredients.toList(), statedNutritionJson = stated), mapOf(rice.id to rice), result)

    @Test fun `a line with a food and a weight is matched`() {
        val line = view(Ingredient("a", "200 g rice", grams = 200.0, gramsSource = GramsSource.STATED, foodId = rice.id)).lines.getValue("a")
        assertThat(line).isEqualTo(LineNutrition(LineState.MATCHED, rice.name, FoodSource.USDA_BUNDLED, 200.0, GramsSource.STATED))
    }

    @Test fun `a line says what it still needs`() {
        val view = view(
            Ingredient("food", "1 zzz"),
            Ingredient("weight", "some rice", foodId = rice.id),
            Ingredient("taste", "salt to taste", notCounted = true, matchStatus = MatchStatus.NOT_COUNTED),
        )
        assertThat(view.lines.getValue("food").state).isEqualTo(LineState.NEEDS_FOOD)
        assertThat(view.lines.getValue("weight").state).isEqualTo(LineState.NEEDS_AMOUNT)
        assertThat(view.lines.getValue("taste").state).isEqualTo(LineState.NOT_COUNTED)
    }

    @Test fun `Fix goes to the first line that needs work, never one left out on purpose`() {
        val view = view(
            Ingredient("taste", "salt to taste", notCounted = true),
            Ingredient("done", "200 g rice", grams = 200.0, foodId = rice.id),
            Ingredient("weight", "some rice", foodId = rice.id),
            Ingredient("food", "1 zzz"),
        )
        assertThat(view.firstMissing).isEqualTo("weight")
    }

    @Test fun `nothing to fix`() {
        assertThat(view(Ingredient("done", "200 g rice", grams = 200.0, foodId = rice.id)).firstMissing).isNull()
    }

    @Test fun `stated nutrition reads known keys and ignores the rest`() {
        val stated = NutritionView.stated("""{"ENERGY_KCAL": 548, "PROTEIN_G": 42.1, "MAGIC": 1, "FAT_G": -3, "SODIUM_MG": "lots"}""")
        assertThat(stated).containsExactly(NutrientKey.ENERGY_KCAL, 548.0, NutrientKey.PROTEIN_G, 42.1)
    }

    @Test fun `unreadable stated nutrition is no stated nutrition`() {
        assertThat(NutritionView.stated(null)).isEmpty()
        assertThat(NutritionView.stated("")).isEmpty()
        assertThat(NutritionView.stated("not json")).isEmpty()
        assertThat(NutritionView.stated("[1, 2]")).isEmpty()
    }

    @Test fun `values follow the chosen basis`() {
        val food = rice.nutrientsPer100g
        val result = NutritionCalculator.calculate(listOf(NutritionCalculator.Line(200.0, food, notCounted = false)), servings = 2.0)
        val view = NutritionView(result, emptyMap(), null, emptyMap())
        assertThat(view.values(NutritionBasis.RECIPE).getValue(NutrientKey.ENERGY_KCAL)).isEqualTo(NutrientValue(260.0, NutritionStatus.CALCULATED, 1.0))
        assertThat(view.values(NutritionBasis.SERVING).getValue(NutrientKey.ENERGY_KCAL).amount).isEqualTo(130.0)
        assertThat(view.values(NutritionBasis.PER_100G).getValue(NutrientKey.ENERGY_KCAL).amount).isEqualTo(130.0)
    }
}
