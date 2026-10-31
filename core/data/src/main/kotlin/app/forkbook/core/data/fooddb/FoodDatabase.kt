package app.forkbook.core.data.fooddb

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Query
import androidx.room.RoomDatabase

/**
 * The bundled, read-only USDA food database (NUT-1, planning/ARCHITECTURE.md §3.2). A separate file from
 * the user database (CLAUDE.md rule 8).
 *
 * It's never migrated: each build of the file has its own [RELEASE], the app copies it from the APK to a
 * file named after that release, and deletes older copies ([FoodDbFiles]). User recipes snapshot the foods
 * they use in `food_cache`, so a newer file never changes saved nutrition.
 */
@Database(
    version = 1,
    exportSchema = true,
    entities = [FoodDbFood::class, FoodDbFts::class, FoodDbPortion::class, FoodDbSynonym::class, FoodDbInfo::class],
)
abstract class FoodDatabase : RoomDatabase() {
    abstract fun foodDao(): FoodDbDao

    companion object {
        /**
         * Must equal the `release` row the build script wrote (FoodDbAssetTest checks it). Bump it with
         * every rebuilt file, or phones keep their old copy.
         */
        const val RELEASE = "2026-10-31.1"
        const val ASSET_PATH = "fooddb/fooddb.db"
    }
}

@Dao
interface FoodDbDao {
    @Query("SELECT * FROM food WHERE fdcId IN (:ids)")
    suspend fun foods(ids: List<Long>): List<FoodDbFood>

    /** Up to [limit] foods whose names match [match], an FTS expression built by FoodSearchText. */
    @Query(
        "SELECT food.* FROM food JOIN food_fts ON food.fdcId = food_fts.rowid " +
            "WHERE food_fts MATCH :match LIMIT :limit",
    )
    suspend fun search(match: String, limit: Int): List<FoodDbFood>

    @Query("SELECT * FROM portion WHERE fdcId = :fdcId ORDER BY id")
    suspend fun portions(fdcId: Long): List<FoodDbPortion>

    @Query("SELECT fdcId FROM synonym WHERE alias = :alias")
    suspend fun synonym(alias: String): Long?

    @Query("SELECT value FROM info WHERE `key` = :key")
    suspend fun info(key: String): String?
}
