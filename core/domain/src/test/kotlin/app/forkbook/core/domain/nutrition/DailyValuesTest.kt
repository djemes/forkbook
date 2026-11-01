package app.forkbook.core.domain.nutrition

import app.forkbook.core.model.NutrientKey
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DailyValuesTest {

    @Test fun wholePercentOfTheDailyValue() {
        assertThat(DailyValues.percent(NutrientKey.VITAMIN_C_MG, 45.0)).isEqualTo(50)
        assertThat(DailyValues.percent(NutrientKey.SODIUM_MG, 2300.0)).isEqualTo(100)
        assertThat(DailyValues.percent(NutrientKey.IRON_MG, 36.0)).isEqualTo(200)
    }

    @Test fun aSmallAmountReadsZero() {
        assertThat(DailyValues.percent(NutrientKey.CALCIUM_MG, 5.0)).isEqualTo(0)
    }

    @Test fun onlyVitaminsAndMineralsHaveOne() {
        assertThat(DailyValues.percent(NutrientKey.PROTEIN_G, 30.0)).isNull()
        assertThat(DailyValues.percent(NutrientKey.ENERGY_KCAL, 500.0)).isNull()
    }
}
