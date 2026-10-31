package app.forkbook.core.domain.nutrition

import app.forkbook.core.domain.nutrition.NutritionCalculator.Line
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.NutritionStatus
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class NutritionCalculatorTest {
    private val flour = mapOf(NutrientKey.ENERGY_KCAL to 364.0, NutrientKey.PROTEIN_G to 10.3, NutrientKey.IRON_MG to 4.64)
    private val butter = mapOf(NutrientKey.ENERGY_KCAL to 717.0, NutrientKey.PROTEIN_G to 0.85)
    private val sugar = mapOf(NutrientKey.ENERGY_KCAL to 387.0)

    @Test fun allMatchedIsCalculated() {
        val r = NutritionCalculator.calculate(listOf(Line(250.0, flour, false), Line(113.0, butter, false)), servings = 4.0)
        assertThat(r.status).isEqualTo(NutritionStatus.CALCULATED)
        val kcal = r.total.getValue(NutrientKey.ENERGY_KCAL)
        assertThat(kcal.amount).isWithin(0.01).of(910.0 + 810.21)
        assertThat(kcal.status).isEqualTo(NutritionStatus.CALCULATED)
        assertThat(r[NutrientKey.ENERGY_KCAL].amount).isWithin(0.01).of((910.0 + 810.21) / 4)
        assertThat(r.missingLines).isEqualTo(0)
        assertThat(r.per100g.getValue(NutrientKey.ENERGY_KCAL).amount).isWithin(0.01).of((910.0 + 810.21) / 363.0 * 100)
    }

    @Test fun aMissingIngredientMakesItPartialAndNeverZero() {
        val r = NutritionCalculator.calculate(listOf(Line(250.0, flour, false), Line(null, butter, false), Line(50.0, null, false)), servings = 2.0)
        assertThat(r.status).isEqualTo(NutritionStatus.PARTIAL)
        assertThat(r.missingLines).isEqualTo(2)
        assertThat(r.countedLines).isEqualTo(3)
        assertThat(r[NutrientKey.ENERGY_KCAL].status).isEqualTo(NutritionStatus.PARTIAL)
        assertThat(r[NutrientKey.ENERGY_KCAL].amount).isWithin(0.01).of(455.0)
        // Part of the weight is unknown, so per 100 g can't be computed.
        assertThat(r.per100g.getValue(NutrientKey.ENERGY_KCAL).status).isEqualTo(NutritionStatus.UNAVAILABLE)
    }

    @Test fun nothingMatchedIsUnavailable() {
        val r = NutritionCalculator.calculate(listOf(Line(null, null, false)), servings = 2.0)
        assertThat(r.status).isEqualTo(NutritionStatus.UNAVAILABLE)
        assertThat(r[NutrientKey.ENERGY_KCAL].amount).isNull()
        assertThat(r[NutrientKey.ENERGY_KCAL].status).isEqualTo(NutritionStatus.UNAVAILABLE)
    }

    @Test fun notCountedLinesAreNotGaps() {
        val r = NutritionCalculator.calculate(listOf(Line(250.0, flour, false), Line(null, null, true)), servings = 1.0)
        assertThat(r.status).isEqualTo(NutritionStatus.CALCULATED)
        assertThat(r.countedLines).isEqualTo(1)
    }

    @Test fun onlyNotCountedLinesIsUnavailable() {
        assertThat(NutritionCalculator.calculate(listOf(Line(null, null, true)), 1.0).status).isEqualTo(NutritionStatus.UNAVAILABLE)
    }

    @Test fun aNutrientSomeFoodsLackIsPartialWithCoverage() {
        val r = NutritionCalculator.calculate(listOf(Line(250.0, flour, false), Line(250.0, sugar, false)), servings = 1.0)
        val iron = r.total.getValue(NutrientKey.IRON_MG)
        assertThat(iron.status).isEqualTo(NutritionStatus.PARTIAL)
        assertThat(iron.coverage).isWithin(1e-9).of(0.5)
        assertThat(NutritionCalculator.isIncomplete(NutrientKey.IRON_MG, iron)).isTrue()
        // Energy is in every food, so the recipe is still calculated.
        assertThat(r.status).isEqualTo(NutritionStatus.CALCULATED)
    }

    @Test fun aNutrientNoFoodHasIsUnavailable() {
        val r = NutritionCalculator.calculate(listOf(Line(250.0, sugar, false)), servings = 1.0)
        assertThat(r[NutrientKey.VITAMIN_D_UG]).isEqualTo(app.forkbook.core.model.NutrientValue.Unavailable)
    }

    @Test fun headlineNutrientsAreNeverIncomplete() {
        val v = app.forkbook.core.model.NutrientValue(100.0, NutritionStatus.PARTIAL, 0.2)
        assertThat(NutritionCalculator.isIncomplete(NutrientKey.PROTEIN_G, v)).isFalse()
    }

    @Test fun cookedWeightSetsPer100g() {
        val r = NutritionCalculator.calculate(listOf(Line(200.0, flour, false)), servings = 2.0, cookedWeightG = 400.0)
        assertThat(r.finalGrams).isEqualTo(400.0)
        assertThat(r.per100g.getValue(NutrientKey.ENERGY_KCAL).amount).isWithin(0.01).of(182.0)
        // Per serving doesn't change with water lost or gained.
        assertThat(r[NutrientKey.ENERGY_KCAL].amount).isWithin(0.01).of(364.0)
    }

    @Test fun scalingChangesTotalsNotServings() {
        val one = NutritionCalculator.calculate(listOf(Line(200.0, flour, false)), servings = 4.0)
        val two = NutritionCalculator.calculate(listOf(Line(200.0, flour, false)), servings = 4.0, scale = 2.0)
        assertThat(two.total.getValue(NutrientKey.ENERGY_KCAL).amount!!).isWithin(0.01).of(one.total.getValue(NutrientKey.ENERGY_KCAL).amount!! * 2)
        assertThat(two[NutrientKey.ENERGY_KCAL].amount!!).isWithin(0.01).of(one[NutrientKey.ENERGY_KCAL].amount!!)
    }

    @Test fun changingServingsChangesPerServing() {
        val four = NutritionCalculator.calculate(listOf(Line(200.0, flour, false)), servings = 4.0)
        val two = NutritionCalculator.calculate(listOf(Line(200.0, flour, false)), servings = 2.0)
        assertThat(two[NutrientKey.ENERGY_KCAL].amount!!).isWithin(0.01).of(four[NutrientKey.ENERGY_KCAL].amount!! * 2)
    }

    @Test fun invalidServingsLeavesPerServingUnavailable() {
        val r = NutritionCalculator.calculate(listOf(Line(200.0, flour, false)), servings = 0.0)
        assertThat(r[NutrientKey.ENERGY_KCAL].status).isEqualTo(NutritionStatus.UNAVAILABLE)
    }
}
