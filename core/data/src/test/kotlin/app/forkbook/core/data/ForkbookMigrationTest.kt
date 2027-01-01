package app.forkbook.core.data

import android.content.Context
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

    /**
     * A v1 file opens with the app's migrations and ends matching the entities. Its recipe is from before format 2, so
     * it's gone by v14 (Phase 8.17), and a recipe saved now reads back.
     */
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
            assertThat(runBlocking { room.recipeDao().recipe("r1") }).isNull()
            assertThat(runBlocking { room.recipeDao().ingredients("r1") }).isEmpty()
            runBlocking {
                room.recipeDao().upsertRecipe(
                    app.forkbook.core.data.db.RecipeEntity(
                        "r2", "New soup", null, null, 2.0, null, null, null, null, false, null, null, null, null,
                        app.forkbook.core.model.Origin.MANUAL, null, null, null, null, null, null, null, false, null,
                        true, false, 10, 10, null, 0,
                    ),
                )
            }
            val recipe = runBlocking { room.recipeDao().recipe("r2") }
            assertThat(recipe!!.title).isEqualTo("New soup")
            assertThat(recipe.isFavorite).isTrue()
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

    /**
     * v14 is recipe format 2 and the clean break (Phase 8.17): recipes from the betas go, with their lines, steps, tags,
     * search rows, the foods only they used, their lines on the shopping list and the Imports queue. What the user
     * typed, moved, matched and set up stays.
     */
    @Test fun migrate13To14() {
        helper.createDatabase(DB, 13).use { db -> seedV13(db) }
        helper.runMigrationsAndValidate(DB, 14, true, ForkbookMigrations.MIGRATION_13_14).use { db ->
            fun count(sql: String) = db.query(sql).use { c ->
                c.moveToFirst()
                c.getInt(0)
            }
            for (table in listOf("recipe", "recipe_ingredient", "recipe_step", "tag", "recipe_tag", "recipe_fts", "import_job")) {
                assertThat(count("SELECT COUNT(*) FROM $table")).isEqualTo(0)
            }
            // The food a remembered match points to stays; the one only the recipe used goes.
            db.query("SELECT id FROM food_cache").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.getString(0)).isEqualTo("USDA_BUNDLED:1")
                assertThat(c.moveToNext()).isFalse()
            }
            assertThat(count("SELECT COUNT(*) FROM ingredient_match_memory")).isEqualTo(1)
            // Typed items stay; the recipe's lines go.
            db.query("SELECT text, checked FROM shopping_item").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.getString(0)).isEqualTo("Paper towels")
                assertThat(c.getInt(1)).isEqualTo(1)
                assertThat(c.moveToNext()).isFalse()
            }
            assertThat(count("SELECT COUNT(*) FROM shopping_aisle_memory")).isEqualTo(1)
            assertThat(count("SELECT COUNT(*) FROM ai_profile")).isEqualTo(1)
            assertThat(count("SELECT COUNT(*) FROM usage_record")).isEqualTo(1)
            // A running timer keeps counting, without the recipe it came from.
            db.query("SELECT label, recipeId, stepIndex, state FROM kitchen_timer").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.getString(0)).isEqualTo("Bake")
                assertThat(c.isNull(1) && c.isNull(2)).isTrue()
                assertThat(c.getString(3)).isEqualTo("RUNNING")
            }

            // The new columns take a format 2 recipe.
            db.execSQL(
                """
                INSERT INTO recipe (id, title, servings, totalMinIsManual, origin, personalOnly, isFavorite, isDraft, createdAt, updatedAt,
                    timesCooked, servingsEstimated, yieldAmount, yieldLabel, unitSystem)
                VALUES ('r2', 'Cookies', 12.0, 0, 'MANUAL', 0, 0, 0, 30, 30, 0, 0, 24.0, 'cookies', 'US')
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO recipe_ingredient (id, recipeId, position, originalText, name, isOptional, notCounted, quantity, unit,
                    canonicalName, note, alternativesJson, aisle, buyName, buyQuantity, buyIsEstimate)
                VALUES ('i2', 'r2', 0, '3 tbsp lemon juice (bottled is fine)', 'lemon juice', 0, 0, 3.0, 'TABLESPOON',
                    'lemon juice', 'bottled is fine', '["lime juice"]', 'PRODUCE', 'lemon', 1.5, 1)
                """.trimIndent(),
            )
            db.execSQL("INSERT INTO recipe_step (id, recipeId, position, text, timerSeconds) VALUES ('s2', 'r2', 0, 'Bake until golden.', 720)")
            db.query("SELECT toTaste, buyUnit, buyIsEstimate FROM recipe_ingredient").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.getInt(0)).isEqualTo(0)
                assertThat(c.isNull(1)).isTrue()
                assertThat(c.getInt(2)).isEqualTo(1)
            }

            checkShoppingV14(db)
        }
    }

    /** v14's shopping list: a typed item from before has nothing to buy stored, and the new columns and table take data. */
    private fun checkShoppingV14(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.query("SELECT name, quantity, unit, aisle, estimate, forName FROM shopping_item").use { c ->
            assertThat(c.moveToFirst()).isTrue()
            assertThat((0..5).filter { it != 4 }.all { c.isNull(it) }).isTrue()
            assertThat(c.getInt(4)).isEqualTo(0)
        }
        // And the list keeps what to buy, and Merge and Split.
        db.execSQL(
            """
            INSERT INTO shopping_item (id, text, scale, recipeId, recipeTitle, checked, position, createdAt, updatedAt,
                name, quantity, unit, aisle, estimate, forName)
            VALUES ('sh9', '3 tbsp lemon juice', 1.5, 'r2', 'Cookies', 0, 9, 30, 30, 'lemon', 1.5, NULL, 'PRODUCE', 1, 'lemon juice')
            """.trimIndent(),
        )
        db.execSQL("INSERT INTO shopping_name_rule (`key`, mergeInto, apart, updatedAt) VALUES ('scallion', 'green onion', 0, 30)")
        db.query("SELECT COUNT(*) FROM shopping_name_rule").use { c ->
            assertThat(c.moveToFirst()).isTrue()
            assertThat(c.getInt(0)).isEqualTo(1)
        }
    }

    /** Opened as the app opens it, a beta's file is copied aside before its recipes go, and a new file leaves no copy. */
    @Test fun aBetasFileIsCopiedBeforeItsRecipesAreCleared() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val legacy = File(context.filesDir, LegacyCopy.DIR)
        legacy.deleteRecursively()
        helper.createDatabase(DB, 13).use { db -> seedV13(db) }

        fun open() = Room.databaseBuilder(context, ForkbookDatabase::class.java, DB)
            .openHelperFactory(LegacyCopy(context))
            .addMigrations(*ForkbookMigrations.ALL)
            .build()
        val room = open()
        try {
            assertThat(runBlocking { room.recipeDao().recipe("r1") }).isNull()
            assertThat(runBlocking { room.shoppingDao().all() }.map { it.text }).containsExactly("Paper towels")
        } finally {
            room.close()
        }

        val copy = File(legacy, LegacyCopy.fileName(13))
        // The Library's card about the removed recipes is due: the file had one.
        val marker = File(legacy, LegacyCopy.CLEARED)
        assertThat(legacy.list()!!.toList()).containsExactly(copy.name, marker.name)
        assertThat(marker.readText()).isEqualTo("1")
        // Reading the copy here is this test's doing: nothing in the app opens it.
        val check = File(context.cacheDir, "legacy-check.db").also { copy.copyTo(it, overwrite = true) }
        android.database.sqlite.SQLiteDatabase.openDatabase(check.path, null, android.database.sqlite.SQLiteDatabase.OPEN_READONLY).use { old ->
            assertThat(old.version).isEqualTo(13)
            old.rawQuery("SELECT title FROM recipe", null).use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.getString(0)).isEqualTo("Lemon tart")
            }
            old.rawQuery("SELECT COUNT(*) FROM recipe_ingredient", null).use { c ->
                c.moveToFirst()
                assertThat(c.getInt(0)).isEqualTo(1)
            }
            old.rawQuery("SELECT COUNT(*) FROM shopping_item", null).use { c ->
                c.moveToFirst()
                assertThat(c.getInt(0)).isEqualTo(2)
            }
        }

        // Opened again at v14, nothing is copied a second time.
        val before = copy.lastModified()
        copy.setLastModified(before - 60_000)
        open().apply {
            runBlocking { recipeDao().recipe("r1") }
            close()
        }
        assertThat(copy.lastModified()).isEqualTo(before - 60_000)
        assertThat(legacy.list()!!.toList()).containsExactly(copy.name, marker.name)

        // A database made new has nothing from before to keep.
        legacy.deleteRecursively()
        Room.databaseBuilder(context, ForkbookDatabase::class.java, "fresh-$DB").openHelperFactory(LegacyCopy(context)).addMigrations(*ForkbookMigrations.ALL).build().apply {
            runBlocking { recipeDao().recipe("r1") }
            close()
        }
        assertThat(legacy.exists()).isFalse()
    }

    /** A beta's database with one of everything the clean break touches or must leave alone. */
    private fun seedV13(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL(
            """
            INSERT INTO recipe (id, title, servings, totalMinIsManual, origin, personalOnly, isFavorite, isDraft, createdAt, updatedAt,
                timesCooked, servingsEstimated, pinOrder, videoUrl)
            VALUES ('r1', 'Lemon tart', 6.0, 0, 'IMPORTED_WEB', 0, 1, 0, 10, 10, 2, 0, 1, 'https://www.youtube.com/watch?v=aaaaaaaaaaa')
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT INTO recipe_ingredient (id, recipeId, position, originalText, name, isOptional, notCounted, foodId)
            VALUES ('i1', 'r1', 0, '2 lemons', 'lemons', 0, 0, 'USDA_BUNDLED:2')
            """.trimIndent(),
        )
        db.execSQL("INSERT INTO recipe_step (id, recipeId, position, text) VALUES ('s1', 'r1', 0, 'Bake for 30 minutes.')")
        db.execSQL("INSERT INTO tag (id, name, kind) VALUES ('t1', 'dessert', 'TAG')")
        db.execSQL("INSERT INTO recipe_tag (recipeId, tagId) VALUES ('r1', 't1')")
        db.execSQL("INSERT INTO recipe_fts (recipeId, title, description, ingredients, tags, cuisine, notes) VALUES ('r1', 'Lemon tart', '', '2 lemons', 'dessert', '', '')")
        for (id in listOf("USDA_BUNDLED:1", "USDA_BUNDLED:2")) {
            db.execSQL(
                "INSERT INTO food_cache (id, source, sourceId, name, nutrientsPer100gJson, portionsJson, fetchedAt) " +
                    "VALUES ('$id', 'USDA_BUNDLED', '${id.substringAfter(':')}', 'Food', '{}', '[]', 5)",
            )
        }
        db.execSQL("INSERT INTO ingredient_match_memory (`key`, foodId, updatedAt) VALUES ('butter', 'USDA_BUNDLED:1', 5)")
        seedV13Rest(db)
    }

    /** What isn't a recipe: the shopping list, the queue, a timer, an AI service and its use. */
    private fun seedV13Rest(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL(
            "INSERT INTO shopping_item (id, text, scale, grams, recipeId, recipeTitle, checked, position, createdAt, updatedAt) " +
                "VALUES ('sh1', '2 lemons', 1.0, NULL, 'r1', 'Lemon tart', 0, 1, 20, 20)",
        )
        db.execSQL(
            "INSERT INTO shopping_item (id, text, scale, grams, recipeId, recipeTitle, checked, position, createdAt, updatedAt) " +
                "VALUES ('sh2', 'Paper towels', 1.0, NULL, NULL, NULL, 1, 2, 21, 21)",
        )
        db.execSQL("INSERT INTO shopping_aisle_memory (`key`, aisle, updatedAt) VALUES ('coconut milk', 'DRINKS', 20)")
        db.execSQL(
            """
            INSERT INTO import_job (id, createdAt, kind, input, status, draftJson, tries, attemptsJson, ignoreCooldown, pagesRead)
            VALUES ('j1', 10, 'TEXT', 'Soup', 'READY_FOR_REVIEW', '{"title":"Soup","ingredients":[{"text":"1 onion"}]}', 0, '[]', 0, 0)
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT INTO import_job (id, createdAt, kind, input, status, tries, attemptsJson, ignoreCooldown, pagesRead)
            VALUES ('j2', 11, 'URL', 'https://example.com/soup', 'QUEUED', 0, '[]', 0, 0)
            """.trimIndent(),
        )
        db.execSQL(
            "INSERT INTO kitchen_timer (id, label, recipeId, stepIndex, durationMs, endsAt, state) VALUES ('k1', 'Bake', 'r1', 0, 1800000, 99, 'RUNNING')",
        )
        db.execSQL(
            """
            INSERT INTO ai_profile (id, name, provider, model, tierLabel, sortOrder, enabled, needsAttention, createdAt, updatedAt)
            VALUES ('a1', 'Gemini', 'GEMINI', 'demo-text', 'Free', 0, 1, 0, 5, 5)
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT INTO usage_record (id, day, profileId, provider, model, requests, answers, rateLimited, failures, inputTokens, outputTokens, createdAt, updatedAt)
            VALUES ('u1', '2026-11-10', 'a1', 'GEMINI', 'demo-text', 3, 3, 0, 0, 900, 300, 5, 5)
            """.trimIndent(),
        )
    }

    /** v15 (Phase 10.1): 1.0's recipes stay as they are, unrated, and the new column and table take data. */
    @Test fun migrate14To15() {
        helper.createDatabase(DB, 14).use { db ->
            db.execSQL(
                """
                INSERT INTO recipe (id, title, servings, totalMinIsManual, origin, personalOnly, isFavorite, isDraft, createdAt, updatedAt,
                    lastCookedAt, timesCooked, servingsEstimated, pinOrder, yieldAmount, yieldLabel, notes, kcalPerServing, nutritionStatus)
                VALUES ('r1', 'Cookies', 12.0, 0, 'MANUAL', 0, 1, 0, 10, 20, 15, 3, 0, 5, 24.0, 'cookies', 'Less sugar', 210.0, 'CALCULATED')
                """.trimIndent(),
            )
            db.execSQL(
                "INSERT INTO recipe_ingredient (id, recipeId, position, originalText, name, isOptional, notCounted, canonicalName) " +
                    "VALUES ('i1', 'r1', 0, '200 g flour', 'flour', 0, 0, 'flour')",
            )
        }
        helper.runMigrationsAndValidate(DB, 15, true, ForkbookMigrations.MIGRATION_14_15).use { db ->
            db.query("SELECT title, timesCooked, lastCookedAt, pinOrder, isFavorite, notes, kcalPerServing, updatedAt, rating FROM recipe").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.getString(0)).isEqualTo("Cookies")
                assertThat((1..4).map { c.getInt(it) }).containsExactly(3, 15, 5, 1).inOrder()
                assertThat(c.getString(5)).isEqualTo("Less sugar")
                assertThat(c.getDouble(6)).isEqualTo(210.0)
                assertThat(c.getInt(7)).isEqualTo(20)
                assertThat(c.isNull(8)).isTrue()
                assertThat(c.moveToNext()).isFalse()
            }
            db.query("SELECT COUNT(*) FROM recipe_ingredient").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.getInt(0)).isEqualTo(1)
            }
            db.execSQL("UPDATE recipe SET rating = 'LOVED'")
            db.execSQL("INSERT INTO taste_signal (id, recipeId, recipeTitle, kind, value, at) VALUES ('rated:r1', 'r1', 'Cookies', 'RATED', 'LOVED', 30)")
            // A signal outlives its recipe.
            db.execSQL("DELETE FROM recipe")
            db.query("SELECT recipeTitle, reason FROM taste_signal").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.getString(0)).isEqualTo("Cookies")
                assertThat(c.isNull(1)).isTrue()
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

    private companion object {
        const val DB = "migration-test.db"
    }
}
