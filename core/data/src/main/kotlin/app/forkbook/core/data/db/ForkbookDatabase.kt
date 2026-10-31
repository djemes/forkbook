package app.forkbook.core.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import app.forkbook.core.model.GramsSource
import app.forkbook.core.model.MatchStatus
import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.Origin
import app.forkbook.core.model.SourcePlatform
import app.forkbook.core.model.TagKind

/**
 * The user database, `forkbook.db`. The bundled food database is a separate file (CLAUDE.md rule 8).
 * Every version bump needs a migration in [ForkbookMigrations] and a test in ForkbookMigrationTest; never
 * destructive fallback.
 */
@Database(
    version = 2,
    exportSchema = true,
    entities = [
        RecipeEntity::class,
        IngredientEntity::class,
        StepEntity::class,
        TagEntity::class,
        RecipeTagEntity::class,
        FoodCacheEntity::class,
        RecipeFtsEntity::class,
        MatchMemoryEntity::class,
    ],
)
@TypeConverters(EnumConverters::class, NutritionConverters::class)
abstract class ForkbookDatabase : RoomDatabase() {
    abstract fun recipeDao(): RecipeDao

    abstract fun nutritionDao(): NutritionDao

    companion object {
        const val FILE_NAME = "forkbook.db"
    }
}

object ForkbookMigrations {

    /**
     * v2 (Phase 2, nutrition): per-serving kcal, protein and status on `recipe` for the Library's nutrition
     * filters, and `ingredient_match_memory`. Existing recipes get null nutrition, calculated on first open.
     */
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `recipe` ADD COLUMN `kcalPerServing` REAL DEFAULT NULL")
            db.execSQL("ALTER TABLE `recipe` ADD COLUMN `proteinGPerServing` REAL DEFAULT NULL")
            db.execSQL("ALTER TABLE `recipe` ADD COLUMN `nutritionStatus` TEXT DEFAULT NULL")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `ingredient_match_memory` " +
                    "(`key` TEXT NOT NULL, `foodId` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`key`))",
            )
        }
    }

    /** Every migration, oldest first. */
    val ALL: Array<Migration> = arrayOf(MIGRATION_1_2)
}

/** Enums are stored by name; unknown names (from a newer app version's backup) read as null where allowed. */
class EnumConverters {
    @TypeConverter fun fromOrigin(value: Origin): String = value.name

    @TypeConverter fun toOrigin(value: String): Origin = Origin.entries.firstOrNull { it.name == value } ?: Origin.MANUAL

    @TypeConverter fun fromPlatform(value: SourcePlatform?): String? = value?.name

    @TypeConverter fun toPlatform(value: String?): SourcePlatform? = SourcePlatform.entries.firstOrNull { it.name == value }

    @TypeConverter fun fromGramsSource(value: GramsSource?): String? = value?.name

    @TypeConverter fun toGramsSource(value: String?): GramsSource? = GramsSource.entries.firstOrNull { it.name == value }

    @TypeConverter fun fromMatchStatus(value: MatchStatus?): String? = value?.name

    @TypeConverter fun toMatchStatus(value: String?): MatchStatus? = MatchStatus.entries.firstOrNull { it.name == value }

    @TypeConverter fun fromTagKind(value: TagKind): String = value.name

    @TypeConverter fun toTagKind(value: String): TagKind = TagKind.entries.firstOrNull { it.name == value } ?: TagKind.TAG
}

/** Nutrition enums (v2), stored by name like the rest. */
class NutritionConverters {
    @TypeConverter fun fromNutritionStatus(value: NutritionStatus?): String? = value?.name

    @TypeConverter fun toNutritionStatus(value: String?): NutritionStatus? = NutritionStatus.entries.firstOrNull { it.name == value }
}
