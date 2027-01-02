package app.forkbook.core.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.db.ForkbookMigrations
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The migrations meal planning brings (Phase 10), from 1.0's database on. Earlier ones are in [ForkbookMigrationTest]. */
@RunWith(AndroidJUnit4::class)
class PlanningMigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        ForkbookDatabase::class.java,
        emptyList(),
        FullPathNames(InstrumentationRegistry.getInstrumentation().targetContext),
    )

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

    /** v16 (Phase 10.2): the shopping list stays as it is, and the plan's tables take data. */
    @Test fun migrate15To16() {
        helper.createDatabase(DB, 15).use { db ->
            db.execSQL(
                "INSERT INTO shopping_item (id, text, scale, recipeId, recipeTitle, checked, position, createdAt, updatedAt, name, estimate) " +
                    "VALUES ('s1', '200 g flour', 2.0, 'r1', 'Cookies', 1, 3, 10, 20, 'flour', 0)",
            )
        }
        helper.runMigrationsAndValidate(DB, 16, true, ForkbookMigrations.MIGRATION_15_16).use { db ->
            db.query("SELECT text, scale, recipeTitle, checked, position, cookId FROM shopping_item").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.getString(0)).isEqualTo("200 g flour")
                assertThat(c.getDouble(1)).isEqualTo(2.0)
                assertThat(c.getString(2)).isEqualTo("Cookies")
                assertThat(listOf(c.getInt(3), c.getInt(4))).containsExactly(1, 3).inOrder()
                assertThat(c.isNull(5)).isTrue()
            }
            db.execSQL("INSERT INTO meal_slot (kind, plannedDays, weight, updatedAt) VALUES ('DINNER', 127, 35, 1)")
            db.execSQL("INSERT INTO fixed_meal (id, name, meal, days, kcal, createdAt, updatedAt) VALUES ('f', 'Work lunch', 'LUNCH', 31, 700.0, 1, 1)")
            db.execSQL(
                "INSERT INTO plan_cook (id, recipeId, recipeTitle, date, servings, goneServings, state, createdAt, updatedAt) " +
                    "VALUES ('c', 'gone', 'Chili', '2027-01-06', 6.0, 0.0, 'PLANNED', 1, 1)",
            )
            db.execSQL(
                "INSERT INTO plan_entry (id, date, meal, position, kind, cookId, title, servings, state, createdAt, updatedAt) " +
                    "VALUES ('e', '2027-01-06', 'DINNER', 1, 'COOK', 'c', 'Chili', 1.0, 'PLANNED', 1, 1)",
            )
            db.query("SELECT storage, kcal FROM plan_entry").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.isNull(0) && c.isNull(1)).isTrue()
            }
        }
    }

    /** v17 (Phase 10.4): what was cooked and planned stays, and the taste table takes data. */
    @Test fun migrate16To17() {
        helper.createDatabase(DB, 16).use { db ->
            db.execSQL("INSERT INTO taste_signal (id, recipeId, recipeTitle, kind, value, reason, at) VALUES ('rated:r1', 'r1', 'Chili', 'RATED', 'LOVED', NULL, 5)")
            db.execSQL("INSERT INTO meal_slot (kind, plannedDays, weight, updatedAt) VALUES ('DINNER', 31, 35, 1)")
        }
        helper.runMigrationsAndValidate(DB, 17, true, ForkbookMigrations.MIGRATION_16_17).use { db ->
            db.query("SELECT (SELECT value FROM taste_signal), (SELECT plannedDays FROM meal_slot)").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.getString(0)).isEqualTo("LOVED")
                assertThat(c.getInt(1)).isEqualTo(31)
            }
            db.execSQL(
                "INSERT INTO taste_rule (id, kind, subject, value, origin, state, updatedAt) VALUES ('FOOD:#peanuts', 'NEVER', 'FOOD', '#PEANUTS', 'USER', 'ACTIVE', 1)",
            )
            db.query("SELECT evidence FROM taste_rule").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.isNull(0)).isTrue()
            }
        }
    }

    private companion object {
        const val DB = "planning-migration-test.db"
    }
}
