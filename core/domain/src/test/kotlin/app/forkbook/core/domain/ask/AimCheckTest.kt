package app.forkbook.core.domain.ask

import app.forkbook.core.model.MealTargets
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.NutrientValue
import app.forkbook.core.model.NutritionStatus
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** A written recipe against its meal targets (DSC-4): what review says and offers. */
class AimCheckTest {

    private fun calc(amount: Double) = NutrientValue(amount, NutritionStatus.CALCULATED, 1.0)
    private fun partial(amount: Double) = NutrientValue(amount, NutritionStatus.PARTIAL, 0.8)

    private fun per(kcal: NutrientValue?, protein: NutrientValue? = null, carbs: NutrientValue? = null, fat: NutrientValue? = null) =
        listOfNotNull(
            kcal?.let { NutrientKey.ENERGY_KCAL to it },
            protein?.let { NutrientKey.PROTEIN_G to it },
            carbs?.let { NutrientKey.CARBS_G to it },
            fat?.let { NutrientKey.FAT_G to it },
        ).toMap()

    private val target = MealTargets(kcalMax = 650.0, proteinMinG = 30.0)

    @Test fun aRecipeWithinItsTargetsFits() {
        val check = AimChecks.check(target, per(calc(540.0), calc(38.0)), servings = 4.0)!!
        assertThat(check.fits).isTrue()
        assertThat(check.servingsThatFit).isNull()
    }

    @Test fun overTheCaloriesOffersMoreServings() {
        // 820 × 4 = 3,280 kcal in the pot: 6 servings bring each to 547 kcal, and protein stays at 36 g.
        val check = AimChecks.check(target, per(calc(820.0), calc(54.0)), servings = 4.0)!!
        assertThat(check.fits).isFalse()
        assertThat(check.misses).containsExactly(AimMiss(NutrientKey.ENERGY_KCAL, 170.0))
        assertThat(check.servingsThatFit).isEqualTo(6)
    }

    @Test fun moreServingsAreNotOfferedWhenProteinWouldFallShort() {
        // 6 servings would leave 26 g protein each, under the target.
        val check = AimChecks.check(target, per(calc(820.0), calc(39.0)), servings = 4.0)!!
        assertThat(check.misses.map { it.key }).containsExactly(NutrientKey.ENERGY_KCAL)
        assertThat(check.servingsThatFit).isNull()
    }

    @Test fun shortOfProteinIsSaidAndOnlyMakeItFitHelps() {
        val check = AimChecks.check(target, per(calc(500.0), calc(22.0)), servings = 2.0)!!
        assertThat(check.misses).containsExactly(AimMiss(NutrientKey.PROTEIN_G, 8.0))
        assertThat(check.servingsThatFit).isNull()
    }

    @Test fun carbsAndFatLimitsCountToo() {
        val targets = MealTargets(carbsMaxG = 30.0, fatMaxG = 15.0)
        val check = AimChecks.check(targets, per(calc(600.0), carbs = calc(45.0), fat = calc(12.0)), servings = 2.0)!!
        assertThat(check.misses).containsExactly(AimMiss(NutrientKey.CARBS_G, 15.0))
        // 90 g of carbs in the pot: 3 servings of 30 g.
        assertThat(check.servingsThatFit).isEqualTo(3)
    }

    @Test fun aPartialNumberCanBeOverButNeverSurelyFits() {
        val over = AimChecks.check(target, per(partial(700.0), calc(40.0)), servings = 4.0)!!
        assertThat(over.misses.map { it.key }).containsExactly(NutrientKey.ENERGY_KCAL)
        val under = AimChecks.check(target, per(partial(500.0), calc(40.0)), servings = 4.0)!!
        assertThat(under.misses).isEmpty()
        assertThat(under.fits).isFalse()
        // Partial protein is a lower bound: it can't show the target is missed.
        assertThat(AimChecks.check(target, per(calc(500.0), partial(10.0)), servings = 4.0)!!.misses).isEmpty()
    }

    @Test fun roundingDoesNotMakeAMiss() {
        assertThat(AimChecks.check(target, per(calc(650.4), calc(29.6)), servings = 4.0)!!.fits).isTrue()
    }

    @Test fun nothingToCheckIsNull() {
        assertThat(AimChecks.check(MealTargets(), per(calc(500.0)), servings = 4.0)).isNull()
        assertThat(AimChecks.check(target, per(NutrientValue.Unavailable, NutrientValue.Unavailable), servings = 4.0)).isNull()
    }

    @Test fun aSplitTooFarIsNotOffered() {
        // 2,600 kcal a serving would need 9 servings from 2: more than four times the recipe.
        assertThat(AimChecks.check(target, per(calc(2600.0), calc(90.0)), servings = 2.0)!!.servingsThatFit).isNull()
    }
}
