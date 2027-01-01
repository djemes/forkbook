package app.forkbook.core.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import app.forkbook.core.model.AiStep
import app.forkbook.core.model.Aisle
import app.forkbook.core.model.GramsSource
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.ImportPhase
import app.forkbook.core.model.ImportProblem
import app.forkbook.core.model.ImportStatus
import app.forkbook.core.model.MatchStatus
import app.forkbook.core.model.MeasureUnit
import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.Origin
import app.forkbook.core.model.Rating
import app.forkbook.core.model.SourcePlatform
import app.forkbook.core.model.TagKind
import app.forkbook.core.model.TasteKind
import app.forkbook.core.model.TasteOrigin
import app.forkbook.core.model.TasteSignalKind
import app.forkbook.core.model.TasteState
import app.forkbook.core.model.TasteSubject
import app.forkbook.core.model.TimerState

/**
 * The user database, `forkbook.db`. The bundled food database is a separate file (CLAUDE.md rule 8).
 * Every version bump needs a migration in [ForkbookMigrations] and a test in ForkbookMigrationTest; never
 * destructive fallback.
 */
@Database(
    version = 17,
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
        KitchenTimerEntity::class,
        ImportJobEntity::class,
        AiProfileEntity::class,
        UsageRecordEntity::class,
        AiResultCacheEntity::class,
        ShoppingItemEntity::class,
        AisleMemoryEntity::class,
        ShoppingNameRuleEntity::class,
        TasteSignalEntity::class,
        MealSlotEntity::class,
        FixedMealEntity::class,
        PlanCookEntity::class,
        PlanEntryEntity::class,
        TasteRuleEntity::class,
    ],
)
@TypeConverters(
    EnumConverters::class,
    NutritionConverters::class,
    TimerConverters::class,
    ImportConverters::class,
    AiConverters::class,
    ShoppingConverters::class,
    TasteConverters::class,
    TasteRuleConverters::class,
    PlanConverters::class,
)
abstract class ForkbookDatabase : RoomDatabase() {
    abstract fun recipeDao(): RecipeDao

    abstract fun nutritionDao(): NutritionDao

    abstract fun timerDao(): TimerDao

    abstract fun importDao(): ImportDao

    abstract fun aiDao(): AiDao

    abstract fun shoppingDao(): ShoppingDao

    abstract fun planDao(): PlanDao

    abstract fun tasteDao(): TasteDao

    abstract fun backupDao(): BackupDao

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

    /** v3 (Phase 3, timers): `kitchen_timer`, so timers survive the app being killed and the phone restarting. */
    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `kitchen_timer` (`id` TEXT NOT NULL, `label` TEXT NOT NULL, `recipeId` TEXT, " +
                    "`stepIndex` INTEGER, `durationMs` INTEGER NOT NULL, `endsAt` INTEGER, `remainingMs` INTEGER, " +
                    "`state` TEXT NOT NULL, PRIMARY KEY(`id`))",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_kitchen_timer_state` ON `kitchen_timer` (`state`)")
        }
    }

    /** v4 (Phase 4, imports): `import_job`, the queue every shared link and pasted text goes through first. */
    val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `import_job` (`id` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `kind` TEXT NOT NULL, " +
                    "`input` TEXT NOT NULL, `platform` TEXT, `status` TEXT NOT NULL, `draftJson` TEXT, `problem` TEXT, " +
                    "`tries` INTEGER NOT NULL, `nextTryAt` INTEGER, `findingSince` INTEGER, `linkedJobId` TEXT, `resultRecipeId` TEXT, " +
                    "PRIMARY KEY(`id`))",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_import_job_status` ON `import_job` (`status`)")
        }
    }

    /**
     * v5 (Phase 4.6, servings on the recipe page): whether a recipe's servings are a guess, and the user's own number
     * from "Save as default servings". Existing recipes keep their servings as stated and have no preferred number.
     */
    val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `recipe` ADD COLUMN `servingsEstimated` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `recipe` ADD COLUMN `preferredServings` REAL DEFAULT NULL")
        }
    }

    /**
     * v6 (Phase 5.1, AI services): `ai_profile` and `usage_record` from Forkcast, and `ai_result_cache` so the same
     * request never costs twice. All start empty; no existing row changes.
     */
    val MIGRATION_5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `ai_profile` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `provider` TEXT NOT NULL, " +
                    "`model` TEXT NOT NULL, `baseUrl` TEXT, `tierLabel` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, `enabled` INTEGER NOT NULL, " +
                    "`needsAttention` INTEGER NOT NULL, `cooldownUntil` INTEGER, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                    "`deletedAt` INTEGER, PRIMARY KEY(`id`))",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_profile_sortOrder` ON `ai_profile` (`sortOrder`)")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `usage_record` (`id` TEXT NOT NULL, `day` TEXT NOT NULL, `profileId` TEXT NOT NULL, " +
                    "`provider` TEXT NOT NULL, `model` TEXT NOT NULL, `requests` INTEGER NOT NULL, `answers` INTEGER NOT NULL, " +
                    "`rateLimited` INTEGER NOT NULL, `failures` INTEGER NOT NULL, `inputTokens` INTEGER NOT NULL, `outputTokens` INTEGER NOT NULL, " +
                    "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_usage_record_day` ON `usage_record` (`day`)")
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_usage_record_day_profileId_model` ON `usage_record` (`day`, `profileId`, `model`)",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `ai_result_cache` (`key` TEXT NOT NULL, `taskId` TEXT NOT NULL, `promptVersion` TEXT NOT NULL, " +
                    "`json` TEXT NOT NULL, `model` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`key`))",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_result_cache_createdAt` ON `ai_result_cache` (`createdAt`)")
        }
    }

    /**
     * v7 (Phase 5.2, AI in link imports): what an import asks an AI and how that went, on `import_job`. Existing
     * entries have no AI step and an empty attempt log; their 25-hour cap counts from when they were added.
     */
    val MIGRATION_6_7 = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            listOf(
                "`aiStep` TEXT",
                "`aiInput` TEXT",
                "`correction` TEXT",
                "`attemptsJson` TEXT NOT NULL DEFAULT '[]'",
                "`runStartedAt` INTEGER",
                "`phase` TEXT",
                "`phaseSince` INTEGER",
                "`activeService` TEXT",
                "`onlyServiceId` TEXT",
                "`ignoreCooldown` INTEGER NOT NULL DEFAULT 0",
                "`aiError` TEXT",
                "`aiErrorDetail` TEXT",
                "`aiErrorService` TEXT",
            ).forEach { db.execSQL("ALTER TABLE `import_job` ADD COLUMN $it") }
        }
    }

    /**
     * v8 (Phase 5.3, cookbooks): a cookbook's recipes, the cookbook a recipe came from, its title, and how far its pages
     * have been read, on `import_job`. Existing entries are links and texts, with none of these.
     */
    val MIGRATION_7_8 = object : Migration(7, 8) {
        override fun migrate(db: SupportSQLiteDatabase) {
            listOf(
                "`candidatesJson` TEXT",
                "`parentJobId` TEXT",
                "`bookTitle` TEXT",
                "`pagesRead` INTEGER NOT NULL DEFAULT 0",
                "`pageCount` INTEGER",
            ).forEach { db.execSQL("ALTER TABLE `import_job` ADD COLUMN $it") }
        }
    }

    /**
     * v9 (Phase 6.1, Ask): carbs and fat per serving on `recipe`, for "low carb" and "under 15 g fat". Existing recipes
     * get them from their own food snapshots at the next start ([app.forkbook.core.data.nutrition.NutritionUpkeep]).
     */
    val MIGRATION_8_9 = object : Migration(8, 9) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `recipe` ADD COLUMN `carbsGPerServing` REAL DEFAULT NULL")
            db.execSQL("ALTER TABLE `recipe` ADD COLUMN `fatGPerServing` REAL DEFAULT NULL")
        }
    }

    /** v10 (Phase 7.1, SHOP-1, SHOP-2): the shopping list, and the aisles the user moved foods to. */
    val MIGRATION_9_10 = object : Migration(9, 10) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `shopping_item` (`id` TEXT NOT NULL, `text` TEXT NOT NULL, `scale` REAL NOT NULL, " +
                    "`grams` REAL, `recipeId` TEXT, `recipeTitle` TEXT, `checked` INTEGER NOT NULL, `position` INTEGER NOT NULL, " +
                    "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_shopping_item_position` ON `shopping_item` (`position`)")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `shopping_aisle_memory` (`key` TEXT NOT NULL, `aisle` TEXT NOT NULL, " +
                    "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`key`))",
            )
        }
    }

    /** v11 (Phase 8.5, LIB-12): a recipe's group correction. Every recipe starts on Automatic. */
    val MIGRATION_10_11 = object : Migration(10, 11) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `recipe` ADD COLUMN `groupCuisine` TEXT DEFAULT NULL")
            db.execSQL("ALTER TABLE `recipe` ADD COLUMN `groupType` TEXT DEFAULT NULL")
        }
    }

    /** v12 (Phase 8.13, LIB-13): "Pin to top". Nothing starts pinned. */
    val MIGRATION_11_12 = object : Migration(11, 12) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `recipe` ADD COLUMN `pinOrder` INTEGER DEFAULT NULL")
        }
    }

    /** v13 (Phase 8.15): a recipe's video link. No recipe starts with one. */
    val MIGRATION_12_13 = object : Migration(12, 13) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `recipe` ADD COLUMN `videoUrl` TEXT DEFAULT NULL")
        }
    }

    /**
     * v14 (Phase 8.17, recipe format 2): the parts of an ingredient line, a recipe's yield in parts and unit system, a
     * step's timer, what each shopping item buys and the shopping list's Merge and Split by name. It is also the clean
     * break the owner chose (2026-11-10): recipes saved by the betas are in the older format and are cleared, with
     * everything that hangs on them: their lines, steps and tags, the search index, food snapshots no remembered match
     * uses, recipe lines on the shopping list, and the Imports queue, whose drafts are in the older format too. Typed
     * shopping items, aisle and match memory, AI services and usage stay.
     * [LegacyCopy] keeps a copy of the file as it was, before this runs.
     */
    val MIGRATION_13_14 = object : Migration(13, 14) {
        override fun migrate(db: SupportSQLiteDatabase) {
            listOf(
                "`canonicalName` TEXT DEFAULT NULL",
                "`note` TEXT DEFAULT NULL",
                "`alternativesJson` TEXT DEFAULT NULL",
                "`aisle` TEXT DEFAULT NULL",
                "`buyName` TEXT DEFAULT NULL",
                "`buyQuantity` REAL DEFAULT NULL",
                "`buyUnit` TEXT DEFAULT NULL",
                "`buyIsEstimate` INTEGER NOT NULL DEFAULT 0",
                "`toTaste` INTEGER NOT NULL DEFAULT 0",
            ).forEach { db.execSQL("ALTER TABLE `recipe_ingredient` ADD COLUMN $it") }
            db.execSQL("ALTER TABLE `recipe` ADD COLUMN `yieldAmount` REAL DEFAULT NULL")
            db.execSQL("ALTER TABLE `recipe` ADD COLUMN `yieldLabel` TEXT DEFAULT NULL")
            db.execSQL("ALTER TABLE `recipe` ADD COLUMN `unitSystem` TEXT DEFAULT NULL")
            db.execSQL("ALTER TABLE `recipe_step` ADD COLUMN `timerSeconds` INTEGER DEFAULT NULL")
            // The shopping list's rows are merged from what each item buys; typed items from before are read from their text.
            listOf(
                "`name` TEXT DEFAULT NULL",
                "`quantity` REAL DEFAULT NULL",
                "`quantityMax` REAL DEFAULT NULL",
                "`unit` TEXT DEFAULT NULL",
                "`aisle` TEXT DEFAULT NULL",
                "`estimate` INTEGER NOT NULL DEFAULT 0",
                "`forName` TEXT DEFAULT NULL",
            ).forEach { db.execSQL("ALTER TABLE `shopping_item` ADD COLUMN $it") }
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `shopping_name_rule` (`key` TEXT NOT NULL, `mergeInto` TEXT, `apart` INTEGER NOT NULL, " +
                    "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`key`))",
            )

            // Children first, so the order holds with or without foreign keys enforced.
            listOf("recipe_tag", "tag", "recipe_ingredient", "recipe_step", "recipe_fts", "recipe", "import_job")
                .forEach { db.execSQL("DELETE FROM `$it`") }
            db.execSQL("DELETE FROM `food_cache` WHERE `id` NOT IN (SELECT `foodId` FROM `ingredient_match_memory`)")
            db.execSQL("DELETE FROM `shopping_item` WHERE `recipeId` IS NOT NULL OR `recipeTitle` IS NOT NULL")
            // A timer keeps counting; the recipe it was started from is gone.
            db.execSQL("UPDATE `kitchen_timer` SET `recipeId` = NULL, `stepIndex` = NULL")
        }
    }

    /** v15 (Phase 10.1, LIB-9): ratings, and what the user likes as it's learned. Nothing starts rated. */
    val MIGRATION_14_15 = object : Migration(14, 15) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `recipe` ADD COLUMN `rating` TEXT DEFAULT NULL")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `taste_signal` (`id` TEXT NOT NULL, `recipeId` TEXT, `recipeTitle` TEXT NOT NULL, " +
                    "`kind` TEXT NOT NULL, `value` TEXT, `reason` TEXT, `at` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_taste_signal_recipeId` ON `taste_signal` (`recipeId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_taste_signal_at` ON `taste_signal` (`at`)")
        }
    }

    /**
     * v16 (Phase 10.2, meal planning): the meals of the day, fixed meals, cooks and planned meals, and which cook a
     * shopping item is for. Nothing that's there changes.
     */
    val MIGRATION_15_16 = object : Migration(15, 16) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `shopping_item` ADD COLUMN `cookId` TEXT DEFAULT NULL")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `meal_slot` (`kind` TEXT NOT NULL, `plannedDays` INTEGER NOT NULL, `weight` INTEGER NOT NULL, " +
                    "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`kind`))",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `fixed_meal` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `meal` TEXT NOT NULL, `days` INTEGER NOT NULL, " +
                    "`kcal` REAL NOT NULL, `proteinG` REAL, `carbsG` REAL, `fatG` REAL, `createdAt` INTEGER NOT NULL, " +
                    "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `plan_cook` (`id` TEXT NOT NULL, `recipeId` TEXT NOT NULL, `recipeTitle` TEXT NOT NULL, " +
                    "`date` TEXT NOT NULL, `servings` REAL NOT NULL, `goneServings` REAL NOT NULL, `state` TEXT NOT NULL, `cookedAt` INTEGER, " +
                    "`nutritionJson` TEXT, `nutritionStatus` TEXT, `shoppedServings` REAL, `createdAt` INTEGER NOT NULL, " +
                    "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_plan_cook_date` ON `plan_cook` (`date`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_plan_cook_recipeId` ON `plan_cook` (`recipeId`)")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `plan_entry` (`id` TEXT NOT NULL, `date` TEXT NOT NULL, `meal` TEXT NOT NULL, `position` INTEGER NOT NULL, " +
                    "`kind` TEXT NOT NULL, `cookId` TEXT, `fixedMealId` TEXT, `title` TEXT NOT NULL, `servings` REAL NOT NULL, `kcal` REAL, " +
                    "`proteinG` REAL, `carbsG` REAL, `fatG` REAL, `storage` TEXT DEFAULT NULL, `state` TEXT NOT NULL, " +
                    "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_plan_entry_date` ON `plan_entry` (`date`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_plan_entry_cookId` ON `plan_entry` (`cookId`)")
        }
    }

    /** v17 (Phase 10.4): what's known about the user's taste. */
    val MIGRATION_16_17 = object : Migration(16, 17) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `taste_rule` (`id` TEXT NOT NULL, `kind` TEXT NOT NULL, `subject` TEXT NOT NULL, `value` TEXT NOT NULL, " +
                    "`origin` TEXT NOT NULL, `state` TEXT NOT NULL, `evidence` INTEGER, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            )
        }
    }

    /** Every migration, oldest first. */
    val ALL: Array<Migration> = arrayOf(
        MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10,
        MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16,
        MIGRATION_16_17,
    )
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

/** Ratings and taste signals (v15), stored by name. An unknown rating reads as none, an unknown signal as just cooked. */
class TasteConverters {
    @TypeConverter fun fromRating(value: Rating?): String? = value?.name

    @TypeConverter fun toRating(value: String?): Rating? = Rating.entries.firstOrNull { it.name == value }

    @TypeConverter fun fromSignal(value: TasteSignalKind): String = value.name

    @TypeConverter fun toSignal(value: String): TasteSignalKind = TasteSignalKind.entries.firstOrNull { it.name == value } ?: TasteSignalKind.COOKED
}

/** What's known about taste (v17), stored by name. An unknown kind or state counts for nothing, as an answered No does. */
class TasteRuleConverters {
    @TypeConverter fun fromKind(value: TasteKind): String = value.name

    @TypeConverter fun toKind(value: String): TasteKind = TasteKind.entries.firstOrNull { it.name == value } ?: TasteKind.DISLIKE

    @TypeConverter fun fromSubject(value: TasteSubject): String = value.name

    @TypeConverter fun toSubject(value: String): TasteSubject = TasteSubject.entries.firstOrNull { it.name == value } ?: TasteSubject.FOOD

    @TypeConverter fun fromTasteOrigin(value: TasteOrigin): String = value.name

    @TypeConverter fun toTasteOrigin(value: String): TasteOrigin = TasteOrigin.entries.firstOrNull { it.name == value } ?: TasteOrigin.USER

    @TypeConverter fun fromTasteState(value: TasteState): String = value.name

    @TypeConverter fun toTasteState(value: String): TasteState = TasteState.entries.firstOrNull { it.name == value } ?: TasteState.DISMISSED
}

/** Timer states (v3), stored by name like the rest. An unknown name reads as finished, which rings nothing. */
class TimerConverters {
    @TypeConverter fun fromTimerState(value: TimerState): String = value.name

    @TypeConverter fun toTimerState(value: String): TimerState = TimerState.entries.firstOrNull { it.name == value } ?: TimerState.DONE
}

/** Aisles (v10), stored by name; an unknown name reads as Other. */
class ShoppingConverters {
    @TypeConverter fun fromAisle(value: Aisle): String = value.name

    @TypeConverter fun toAisle(value: String): Aisle = Aisle.entries.firstOrNull { it.name == value } ?: Aisle.OTHER

    @TypeConverter fun fromUnit(value: MeasureUnit?): String? = value?.name

    /** An unknown unit reads as none: the item still shows, as a count. */
    @TypeConverter fun toUnit(value: String?): MeasureUnit? = value?.let { v -> MeasureUnit.entries.firstOrNull { it.name == v } }
}

/** Import enums (v4), stored by name like the rest. An unknown status reads as failed, so nothing runs by surprise. */
class ImportConverters {
    @TypeConverter fun fromKind(value: ImportKind): String = value.name

    @TypeConverter fun toKind(value: String): ImportKind = ImportKind.entries.firstOrNull { it.name == value } ?: ImportKind.TEXT

    @TypeConverter fun fromStatus(value: ImportStatus): String = value.name

    @TypeConverter fun toStatus(value: String): ImportStatus = ImportStatus.entries.firstOrNull { it.name == value } ?: ImportStatus.FAILED

    @TypeConverter fun fromProblem(value: ImportProblem?): String? = value?.name

    @TypeConverter fun toProblem(value: String?): ImportProblem? = ImportProblem.entries.firstOrNull { it.name == value }

    @TypeConverter fun fromAiStep(value: AiStep?): String? = value?.name

    @TypeConverter fun toAiStep(value: String?): AiStep? = AiStep.entries.firstOrNull { it.name == value }

    @TypeConverter fun fromPhase(value: ImportPhase?): String? = value?.name

    @TypeConverter fun toPhase(value: String?): ImportPhase? = ImportPhase.entries.firstOrNull { it.name == value }
}
