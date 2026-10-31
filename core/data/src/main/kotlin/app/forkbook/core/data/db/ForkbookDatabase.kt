package app.forkbook.core.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import app.forkbook.core.model.GramsSource
import app.forkbook.core.model.MatchStatus
import app.forkbook.core.model.Origin
import app.forkbook.core.model.SourcePlatform
import app.forkbook.core.model.TagKind

/**
 * The user database, `forkbook.db`. The bundled food database is a separate file (CLAUDE.md rule 8).
 * Every version bump needs a migration in [ForkbookMigrations] and a test in ForkbookMigrationTest; never
 * destructive fallback.
 */
@Database(
    version = 1,
    exportSchema = true,
    entities = [
        RecipeEntity::class,
        IngredientEntity::class,
        StepEntity::class,
        TagEntity::class,
        RecipeTagEntity::class,
        FoodCacheEntity::class,
        RecipeFtsEntity::class,
    ],
)
@TypeConverters(EnumConverters::class)
abstract class ForkbookDatabase : RoomDatabase() {
    abstract fun recipeDao(): RecipeDao

    companion object {
        const val FILE_NAME = "forkbook.db"
    }
}

object ForkbookMigrations {
    /** Every migration, oldest first. Version 1 is the first schema, so there are none yet. */
    val ALL: Array<Migration> = emptyArray()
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
