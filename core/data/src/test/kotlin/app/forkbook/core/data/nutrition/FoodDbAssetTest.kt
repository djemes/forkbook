package app.forkbook.core.data.nutrition

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.TestDb
import app.forkbook.core.data.fooddb.FoodDatabase
import app.forkbook.core.data.fooddb.FoodDbFiles
import app.forkbook.core.model.NutrientKey
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The bundled file opens with Room as built, and matches the release the app expects. */
@RunWith(AndroidJUnit4::class)
class FoodDbAssetTest {
    private val dao = TestDb.shared(ApplicationProvider.getApplicationContext()).foodDao()

    @Test fun releaseMatchesTheApp() = runBlocking {
        assertThat(dao.info("release")).isEqualTo(FoodDatabase.RELEASE)
        assertThat(dao.info("dataset.SR_LEGACY")).contains("2018-04")
    }

    @Test fun foodsHaveNutrientsAndPortions() = runBlocking {
        val onion = dao.foods(listOf(170000L)).single()
        assertThat(onion.name).isEqualTo("Onions, raw")
        assertThat(onion.toNutrients()[NutrientKey.ENERGY_KCAL]).isEqualTo(40.0)
        assertThat(dao.portions(170000L).map { it.label }).contains("cup, chopped")
    }

    @Test fun absentNutrientsAreMissingNotZero() = runBlocking {
        // SR Legacy has no added-sugar values at all.
        val onion = dao.foods(listOf(170000L)).single()
        assertThat(onion.toNutrients()).doesNotContainKey(NutrientKey.ADDED_SUGARS_G)
    }

    @Test fun synonymsAndSearchWork() = runBlocking {
        assertThat(dao.synonym("scallion")).isEqualTo(170005L)
        assertThat(dao.search("onions raw", 10).map { it.name }).contains("Onions, raw")
        // Porter stemming: the singular finds the plural.
        assertThat(dao.search("tomato", 200).map { it.name }).contains("Tomatoes, red, ripe, raw, year round average")
    }

    @Test fun olderCopiesAreDeleted() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val current = FoodDbFiles.file(context)
        current.parentFile!!.mkdirs()
        val old = File(current.parentFile, "fooddb-2020-01-01.1.db").apply { writeText("old") }
        val oldWal = File(current.parentFile, "fooddb-2020-01-01.1.db-wal").apply { writeText("old") }
        val keep = File(current.parentFile, current.name + "-wal").apply { writeText("keep") }
        FoodDbFiles.deleteOthers(current)
        assertThat(old.exists() || oldWal.exists()).isFalse()
        assertThat(keep.exists()).isTrue()
    }

    @Test fun theFileIsOutsideBackups() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        assertThat(FoodDbFiles.file(context).path).startsWith(context.noBackupFilesDir.path)
    }
}
