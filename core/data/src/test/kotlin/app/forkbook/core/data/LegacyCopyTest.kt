package app.forkbook.core.data

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.db.ForkbookMigrations
import app.forkbook.core.data.db.LegacyCopy
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Phase 8.17: the Library's card about removed recipes is due only when the beta's file had some. */
@RunWith(AndroidJUnit4::class)
class LegacyCopyTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        ForkbookDatabase::class.java,
        emptyList(),
        FullPathNames(InstrumentationRegistry.getInstrumentation().targetContext),
    )

    @Test fun aBetasFileWithNoRecipesLeavesNoCard() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val legacy = File(context.filesDir, LegacyCopy.DIR)
        legacy.deleteRecursively()
        helper.createDatabase(DB, 13).close()
        Room.databaseBuilder(context, ForkbookDatabase::class.java, DB).openHelperFactory(LegacyCopy(context)).addMigrations(*ForkbookMigrations.ALL).build().apply {
            runBlocking { recipeDao().recipe("r1") }
            close()
        }
        assertThat(legacy.list()!!.toList()).containsExactly(LegacyCopy.fileName(13))
    }

    private companion object {
        const val DB = "legacy-copy-test.db"
    }
}
