package app.forkbook.core.data

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.db.ForkbookMigrations
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Migration tests (CLAUDE.md rule 8). Each schema version's exported JSON in `core/data/schemas` is the
 * starting point. For every new version N, add a test that creates version N-1 with real rows, runs the
 * migrations with [MigrationTestHelper.runMigrationsAndValidate], and reads the rows back through Room.
 */
@RunWith(AndroidJUnit4::class)
class ForkbookMigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), ForkbookDatabase::class.java)

    /** The exported v1 schema matches the entities, and a v1 file opens with the app's migrations. */
    @Test fun version1FileOpensAndReadsBack() {
        helper.createDatabase(DB, 1).use { db ->
            db.execSQL(
                """
                INSERT INTO recipe (id, title, servings, totalMinIsManual, origin, personalOnly, isFavorite, isDraft, createdAt, updatedAt, timesCooked)
                VALUES ('r1', 'Old soup', 2.0, 0, 'MANUAL', 0, 1, 0, 10, 10, 0)
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO recipe_ingredient (id, recipeId, position, originalText, name, isOptional, notCounted)
                VALUES ('i1', 'r1', 0, '1 onion', '1 onion', 0, 0)
                """.trimIndent(),
            )
        }
        helper.runMigrationsAndValidate(DB, 1, true, *ForkbookMigrations.ALL).close()

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val room = Room.databaseBuilder(context, ForkbookDatabase::class.java, DB).addMigrations(*ForkbookMigrations.ALL).build()
        try {
            val recipe = runBlocking { room.recipeDao().recipe("r1") }
            assertThat(recipe!!.title).isEqualTo("Old soup")
            assertThat(recipe.isFavorite).isTrue()
            assertThat(runBlocking { room.recipeDao().ingredients("r1") }.single().originalText).isEqualTo("1 onion")
        } finally {
            room.close()
        }
    }

    private companion object {
        const val DB = "migration-test.db"
    }
}
