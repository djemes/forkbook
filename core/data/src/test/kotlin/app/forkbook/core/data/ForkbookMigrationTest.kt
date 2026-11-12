package app.forkbook.core.data

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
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
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        ForkbookDatabase::class.java,
        emptyList(),
        FullPathNames(InstrumentationRegistry.getInstrumentation().targetContext),
    )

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

    /** v1 → v2 adds the nutrition summary columns (null) and match memory, and keeps every row. */
    @Test fun migrate1To2() {
        helper.createDatabase(DB, 1).use { db ->
            db.execSQL(
                """
                INSERT INTO recipe (id, title, servings, totalMinIsManual, origin, personalOnly, isFavorite, isDraft, createdAt, updatedAt, timesCooked)
                VALUES ('r1', 'Old soup', 2.0, 0, 'MANUAL', 0, 0, 0, 10, 10, 0)
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO recipe_ingredient (id, recipeId, position, originalText, name, isOptional, notCounted)
                VALUES ('i1', 'r1', 0, '2 cups whole milk', '2 cups whole milk', 0, 0)
                """.trimIndent(),
            )
        }
        helper.runMigrationsAndValidate(DB, 2, true, ForkbookMigrations.MIGRATION_1_2).use { db ->
            db.query("SELECT kcalPerServing, proteinGPerServing, nutritionStatus FROM recipe WHERE id = 'r1'").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.isNull(0) && c.isNull(1) && c.isNull(2)).isTrue()
            }
            db.query("SELECT COUNT(*) FROM ingredient_match_memory").use { c ->
                c.moveToFirst()
                assertThat(c.getInt(0)).isEqualTo(0)
            }
        }
    }

    /** v2 → v3 adds an empty `kitchen_timer` and keeps every row. */
    @Test fun migrate2To3() {
        helper.createDatabase(DB, 2).use { db ->
            db.execSQL(
                """
                INSERT INTO recipe (id, title, servings, totalMinIsManual, origin, personalOnly, isFavorite, isDraft, createdAt, updatedAt, timesCooked)
                VALUES ('r1', 'Old soup', 2.0, 0, 'MANUAL', 0, 0, 0, 10, 10, 3)
                """.trimIndent(),
            )
        }
        helper.runMigrationsAndValidate(DB, 3, true, ForkbookMigrations.MIGRATION_2_3).use { db ->
            db.query("SELECT timesCooked FROM recipe WHERE id = 'r1'").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.getInt(0)).isEqualTo(3)
            }
            db.query("SELECT COUNT(*) FROM kitchen_timer").use { c ->
                c.moveToFirst()
                assertThat(c.getInt(0)).isEqualTo(0)
            }
        }
    }

    /** v3 → v4 adds an empty `import_job` and keeps every row. */
    @Test fun migrate3To4() {
        helper.createDatabase(DB, 3).use { db ->
            db.execSQL("INSERT INTO kitchen_timer (id, label, durationMs, state) VALUES ('t1', 'Bake', 60000, 'PAUSED')")
        }
        helper.runMigrationsAndValidate(DB, 4, true, ForkbookMigrations.MIGRATION_3_4).use { db ->
            db.query("SELECT label FROM kitchen_timer").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.getString(0)).isEqualTo("Bake")
            }
            db.query("SELECT COUNT(*) FROM import_job").use { c ->
                c.moveToFirst()
                assertThat(c.getInt(0)).isEqualTo(0)
            }
        }
    }

    /** v4 → v5 adds the servings estimate (off) and the saved default (none), and keeps every recipe's servings. */
    @Test fun migrate4To5() {
        helper.createDatabase(DB, 4).use { db ->
            db.execSQL(
                """
                INSERT INTO recipe (id, title, servings, totalMinIsManual, origin, personalOnly, isFavorite, isDraft, createdAt, updatedAt, timesCooked)
                VALUES ('r1', 'Old soup', 6.0, 0, 'MANUAL', 0, 0, 0, 10, 10, 0)
                """.trimIndent(),
            )
        }
        helper.runMigrationsAndValidate(DB, 5, true, ForkbookMigrations.MIGRATION_4_5).use { db ->
            db.query("SELECT servings, servingsEstimated, preferredServings FROM recipe WHERE id = 'r1'").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.getDouble(0)).isEqualTo(6.0)
                assertThat(c.getInt(1)).isEqualTo(0)
                assertThat(c.isNull(2)).isTrue()
            }
        }
    }

    /** v5 → v6 adds the AI tables, empty, and keeps every recipe. */
    @Test fun migrate5To6() {
        helper.createDatabase(DB, 5).use { db ->
            db.execSQL(
                """
                INSERT INTO recipe (id, title, servings, totalMinIsManual, origin, personalOnly, isFavorite, isDraft, createdAt, updatedAt, timesCooked,
                    servingsEstimated)
                VALUES ('r1', 'Old soup', 6.0, 0, 'MANUAL', 0, 0, 0, 10, 10, 0, 1)
                """.trimIndent(),
            )
        }
        helper.runMigrationsAndValidate(DB, 6, true, ForkbookMigrations.MIGRATION_5_6).use { db ->
            db.query("SELECT title, servingsEstimated FROM recipe WHERE id = 'r1'").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.getString(0)).isEqualTo("Old soup")
                assertThat(c.getInt(1)).isEqualTo(1)
            }
            for (table in listOf("ai_profile", "usage_record", "ai_result_cache")) {
                db.query("SELECT COUNT(*) FROM $table").use { c ->
                    c.moveToFirst()
                    assertThat(c.getInt(0)).isEqualTo(0)
                }
            }
        }
    }

    /** v6 → v7 adds the AI fields to `import_job`: an entry waiting keeps everything, with no AI step and no attempts. */
    @Test fun migrate6To7() {
        helper.createDatabase(DB, 6).use { db ->
            db.execSQL(
                """
                INSERT INTO import_job (id, createdAt, kind, input, status, draftJson, tries, nextTryAt)
                VALUES ('j1', 10, 'URL', 'https://a.example/soup', 'QUEUED', '{"title":"Soup"}', 1, 40)
                """.trimIndent(),
            )
        }
        helper.runMigrationsAndValidate(DB, 7, true, ForkbookMigrations.MIGRATION_6_7).use { db ->
            db.query("SELECT input, status, draftJson, tries, nextTryAt, aiStep, attemptsJson, runStartedAt, ignoreCooldown FROM import_job").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.getString(0)).isEqualTo("https://a.example/soup")
                assertThat(c.getString(1)).isEqualTo("QUEUED")
                assertThat(c.getString(2)).isEqualTo("""{"title":"Soup"}""")
                assertThat(c.getInt(3)).isEqualTo(1)
                assertThat(c.getLong(4)).isEqualTo(40)
                assertThat(c.isNull(5)).isTrue()
                assertThat(c.getString(6)).isEqualTo("[]")
                assertThat(c.isNull(7)).isTrue()
                assertThat(c.getInt(8)).isEqualTo(0)
            }
        }
    }

    /** v7 → v8 adds the cookbook fields to `import_job`: an entry keeps everything and is no cookbook. */
    @Test fun migrate7To8() {
        helper.createDatabase(DB, 7).use { db ->
            db.execSQL(
                """
                INSERT INTO import_job (id, createdAt, kind, input, status, draftJson, tries, aiStep, aiInput, attemptsJson, ignoreCooldown)
                VALUES ('j1', 10, 'TEXT', 'Soup', 'WAITING_AI_QUOTA', '{"title":"Soup"}', 2, 'PARSE_TEXT', 'Soup', '[]', 0)
                """.trimIndent(),
            )
        }
        helper.runMigrationsAndValidate(DB, 8, true, ForkbookMigrations.MIGRATION_7_8).use { db ->
            db.query("SELECT status, draftJson, aiStep, candidatesJson, parentJobId, bookTitle, pagesRead, pageCount FROM import_job").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.getString(0)).isEqualTo("WAITING_AI_QUOTA")
                assertThat(c.getString(1)).isEqualTo("""{"title":"Soup"}""")
                assertThat(c.getString(2)).isEqualTo("PARSE_TEXT")
                assertThat(c.isNull(3)).isTrue()
                assertThat(c.isNull(4)).isTrue()
                assertThat(c.isNull(5)).isTrue()
                assertThat(c.getInt(6)).isEqualTo(0)
                assertThat(c.isNull(7)).isTrue()
            }
        }
    }

    @Test fun migrate8To9() {
        helper.createDatabase(DB, 8).use { db ->
            db.execSQL(
                """
                INSERT INTO recipe (id, title, servings, totalMinIsManual, origin, personalOnly, isFavorite, isDraft, createdAt, updatedAt,
                    timesCooked, kcalPerServing, proteinGPerServing, nutritionStatus, servingsEstimated)
                VALUES ('r1', 'Soup', 2.0, 0, 'MANUAL', 0, 0, 0, 10, 10, 0, 300.0, 12.0, 'CALCULATED', 0)
                """.trimIndent(),
            )
        }
        helper.runMigrationsAndValidate(DB, 9, true, ForkbookMigrations.MIGRATION_8_9).use { db ->
            db.query("SELECT title, kcalPerServing, nutritionStatus, carbsGPerServing, fatGPerServing FROM recipe").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.getString(0)).isEqualTo("Soup")
                assertThat(c.getDouble(1)).isEqualTo(300.0)
                assertThat(c.getString(2)).isEqualTo("CALCULATED")
                assertThat(c.isNull(3)).isTrue()
                assertThat(c.isNull(4)).isTrue()
            }
        }
    }

    /** v10 adds the shopping list; everything already there stays. */
    @Test fun migrate9To10() {
        helper.createDatabase(DB, 9).use { db ->
            db.execSQL(
                """
                INSERT INTO recipe (id, title, servings, totalMinIsManual, origin, personalOnly, isFavorite, isDraft, createdAt, updatedAt,
                    timesCooked, kcalPerServing, proteinGPerServing, nutritionStatus, servingsEstimated, carbsGPerServing, fatGPerServing)
                VALUES ('r1', 'Soup', 2.0, 0, 'MANUAL', 0, 0, 0, 10, 10, 0, 300.0, 12.0, 'CALCULATED', 0, 30.0, 9.0)
                """.trimIndent(),
            )
        }
        helper.runMigrationsAndValidate(DB, 10, true, ForkbookMigrations.MIGRATION_9_10).use { db ->
            db.query("SELECT title, carbsGPerServing FROM recipe").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.getString(0)).isEqualTo("Soup")
                assertThat(c.getDouble(1)).isEqualTo(30.0)
            }
            db.execSQL(
                "INSERT INTO shopping_item (id, text, scale, grams, recipeId, recipeTitle, checked, position, createdAt, updatedAt) " +
                    "VALUES ('s1', '2 onions', 1.5, 220.0, 'r1', 'Soup', 0, 1, 20, 20)",
            )
            db.query("SELECT text, scale, recipeTitle, checked FROM shopping_item").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.getString(0)).isEqualTo("2 onions")
                assertThat(c.getDouble(1)).isEqualTo(1.5)
                assertThat(c.getString(2)).isEqualTo("Soup")
                assertThat(c.getInt(3)).isEqualTo(0)
            }
            db.execSQL("INSERT INTO shopping_aisle_memory (`key`, aisle, updatedAt) VALUES ('coconut milk', 'DRINKS', 20)")
            db.query("SELECT aisle FROM shopping_aisle_memory").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.getString(0)).isEqualTo("DRINKS")
            }
        }
    }

    /** v11 adds the group correction; every recipe starts on Automatic and keeps everything else. */
    @Test fun migrate10To11() {
        helper.createDatabase(DB, 10).use { db ->
            db.execSQL(
                """
                INSERT INTO recipe (id, title, servings, totalMinIsManual, origin, personalOnly, isFavorite, isDraft, createdAt, updatedAt,
                    timesCooked, kcalPerServing, proteinGPerServing, nutritionStatus, servingsEstimated, carbsGPerServing, fatGPerServing)
                VALUES ('r1', 'Lasagna', 4.0, 0, 'MANUAL', 0, 1, 0, 10, 10, 0, 600.0, 30.0, 'CALCULATED', 0, 50.0, 25.0)
                """.trimIndent(),
            )
        }
        helper.runMigrationsAndValidate(DB, 11, true, ForkbookMigrations.MIGRATION_10_11).use { db ->
            db.query("SELECT title, isFavorite, fatGPerServing, groupCuisine, groupType FROM recipe").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.getString(0)).isEqualTo("Lasagna")
                assertThat(c.getInt(1)).isEqualTo(1)
                assertThat(c.getDouble(2)).isEqualTo(25.0)
                assertThat(c.isNull(3)).isTrue()
                assertThat(c.isNull(4)).isTrue()
            }
            db.execSQL("UPDATE recipe SET groupCuisine = 'brazilian' WHERE id = 'r1'")
            db.query("SELECT groupCuisine, groupType FROM recipe").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.getString(0)).isEqualTo("brazilian")
                assertThat(c.isNull(1)).isTrue()
            }
        }
    }

    /** v12 adds "Pin to top"; nothing starts pinned and everything else stays. */
    @Test fun migrate11To12() {
        helper.createDatabase(DB, 11).use { db ->
            db.execSQL(
                """
                INSERT INTO recipe (id, title, servings, totalMinIsManual, origin, personalOnly, isFavorite, isDraft, createdAt, updatedAt,
                    timesCooked, servingsEstimated, groupCuisine)
                VALUES ('r1', 'Lasagna', 4.0, 0, 'MANUAL', 0, 1, 0, 10, 10, 0, 0, 'italian')
                """.trimIndent(),
            )
        }
        helper.runMigrationsAndValidate(DB, 12, true, ForkbookMigrations.MIGRATION_11_12).use { db ->
            db.query("SELECT title, isFavorite, groupCuisine, pinOrder FROM recipe").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.getString(0)).isEqualTo("Lasagna")
                assertThat(c.getInt(1)).isEqualTo(1)
                assertThat(c.getString(2)).isEqualTo("italian")
                assertThat(c.isNull(3)).isTrue()
            }
            db.execSQL("UPDATE recipe SET pinOrder = -1 WHERE id = 'r1'")
            db.query("SELECT pinOrder FROM recipe").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.getLong(0)).isEqualTo(-1L)
            }
        }
    }

    /** v13 adds a recipe's video link; no recipe starts with one, and everything else stays. */
    @Test fun migrate12To13() {
        helper.createDatabase(DB, 12).use { db ->
            db.execSQL(
                """
                INSERT INTO recipe (id, title, servings, totalMinIsManual, origin, personalOnly, isFavorite, isDraft, createdAt, updatedAt,
                    timesCooked, servingsEstimated, sourceUrl, pinOrder)
                VALUES ('r1', 'Lemon tart', 6.0, 0, 'IMPORTED_WEB', 0, 0, 0, 10, 10, 0, 0, 'https://example.com/tart', 3)
                """.trimIndent(),
            )
        }
        helper.runMigrationsAndValidate(DB, 13, true, ForkbookMigrations.MIGRATION_12_13).use { db ->
            db.query("SELECT title, sourceUrl, pinOrder, videoUrl FROM recipe").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.getString(0)).isEqualTo("Lemon tart")
                assertThat(c.getString(1)).isEqualTo("https://example.com/tart")
                assertThat(c.getLong(2)).isEqualTo(3L)
                assertThat(c.isNull(3)).isTrue()
            }
            db.execSQL("UPDATE recipe SET videoUrl = 'https://www.youtube.com/watch?v=aaaaaaaaaaa' WHERE id = 'r1'")
            db.query("SELECT videoUrl FROM recipe").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.getString(0)).isEqualTo("https://www.youtube.com/watch?v=aaaaaaaaaaa")
            }
        }
    }

    /** After v9, a recipe's carbs and fat come from its own food snapshots, without matching again (rule 12). */
    @Test fun recipesFromBeforeV9GetCarbsAndFat() {
        val t = TestDb()
        try {
            kotlinx.coroutines.runBlocking {
                val saved = t.repository.save(
                    app.forkbook.core.model.Recipe(
                        id = "r1",
                        title = "Milk",
                        servings = 2.0,
                        ingredients = listOf(app.forkbook.core.model.Ingredient("i1", "2 cups whole milk")),
                    ),
                )
                val stored = t.db.recipeDao().recipe("r1")!!
                val carbs = stored.carbsGPerServing!!
                val fat = stored.fatGPerServing!!
                // As a v8 database left it after the migration.
                t.db.nutritionDao().setCarbsAndFat("r1", null, null)
                app.forkbook.core.data.nutrition.NutritionUpkeep(t.db, t.repository, t.nutrition).fillCarbsAndFat()
                val row = t.db.recipeDao().recipe("r1")!!
                assertThat(row.carbsGPerServing).isEqualTo(carbs)
                assertThat(row.fatGPerServing).isEqualTo(fat)
                assertThat(row.updatedAt).isEqualTo(stored.updatedAt)
                assertThat(t.repository.get("r1")!!.ingredients).isEqualTo(saved.ingredients)
                assertThat(t.db.nutritionDao().withoutCarbsAndFat()).isEmpty()
            }
        } finally {
            t.close()
        }
    }

    /** After the migration, a v1 recipe's nutrition is calculated once, offline. */
    @Test fun v1RecipesGetTheirNutritionCalculated() {
        val t = TestDb()
        try {
            runBlocking {
                // A row as v1 left it: no parse, no match, no summary.
                t.db.recipeDao().upsertRecipe(
                    app.forkbook.core.data.db.RecipeEntity(
                        "r1", "Old soup", null, null, 2.0, null, null, null, null, false, null, null, null, null,
                        app.forkbook.core.model.Origin.MANUAL, null, null, null, null, null, null, null, false, null,
                        false, false, 10, 10, null, 0,
                    ),
                )
                t.db.recipeDao().insertIngredients(
                    listOf(
                        app.forkbook.core.data.db.IngredientEntity(
                            "i1", "r1", 0, null, "2 cups whole milk", null, null, null, null, "2 cups whole milk", null,
                            false, false, null, null, null, null, null,
                        ),
                    ),
                )
                app.forkbook.core.data.nutrition.NutritionUpkeep(t.db, t.repository, t.nutrition).calculateMissing()
                val row = t.db.recipeDao().recipe("r1")!!
                assertThat(row.nutritionStatus).isEqualTo(app.forkbook.core.model.NutritionStatus.CALCULATED)
                // 2 cups whole milk: 2 × 244 g × 61 kcal/100 g ÷ 2 servings.
                assertThat(row.kcalPerServing!!).isWithin(2.0).of(148.8)
                assertThat(t.db.nutritionDao().uncalculated()).isEmpty()
            }
        } finally {
            t.close()
        }
    }

    /**
     * Room's driver accepts a database file only when the open helper's name equals the path asked for, or what follows
     * its last "/". On Windows the path has backslashes, so neither held and every test here failed on a PC. The helper
     * answers with the whole path instead, which equals the path asked for on every system.
     */
    private class FullPathNames(private val context: Context) : SupportSQLiteOpenHelper.Factory {
        private val framework = FrameworkSQLiteOpenHelperFactory()

        override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper {
            val helper = framework.create(configuration)
            val path = configuration.name?.let { context.getDatabasePath(it).absolutePath }
            return object : SupportSQLiteOpenHelper by helper {
                override val databaseName: String? get() = path ?: helper.databaseName
            }
        }
    }

    private companion object {
        const val DB = "migration-test.db"
    }
}
