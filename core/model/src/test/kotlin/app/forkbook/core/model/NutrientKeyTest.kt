package app.forkbook.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class NutrientKeyTest {

    /** The names are the contract with Forkcast's share format: append only, same order. */
    @Test fun namesMatchForkcast() {
        assertThat(NutrientKey.entries.map { it.name }).containsExactly(
            "ENERGY_KCAL", "PROTEIN_G", "CARBS_G", "FAT_G", "SAT_FAT_G", "TRANS_FAT_G", "MONO_FAT_G", "POLY_FAT_G",
            "CHOLESTEROL_MG", "FIBER_G", "SUGARS_G", "ADDED_SUGARS_G", "SODIUM_MG", "POTASSIUM_MG", "CALCIUM_MG",
            "IRON_MG", "MAGNESIUM_MG", "VITAMIN_A_UG", "VITAMIN_C_MG", "VITAMIN_D_UG", "VITAMIN_B12_UG",
            "CAFFEINE_MG", "ALCOHOL_G", "WATER_G",
        ).inOrder()
    }
}
