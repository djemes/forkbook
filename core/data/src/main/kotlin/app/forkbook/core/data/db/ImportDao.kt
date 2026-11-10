package app.forkbook.core.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.SourcePlatform
import kotlinx.coroutines.flow.Flow

/** A recipe's link, for "You already have this". */
data class RecipeLink(val id: String, val sourceUrl: String)

data class RecipeTitle(val id: String, val title: String)

/** A recipe's source, for "Find videos for my recipes" (Phase 8.15). */
data class RecipeSourceRow(val id: String, val title: String, val sourceUrl: String, val sourcePlatform: SourcePlatform?)

@Dao
interface ImportDao {
    @Query("SELECT * FROM import_job WHERE status NOT IN ('SAVED', 'DISCARDED') ORDER BY createdAt DESC")
    fun observeActive(): Flow<List<ImportJobEntity>>

    @Query("SELECT * FROM import_job WHERE id = :id")
    suspend fun job(id: String): ImportJobEntity?

    @Query("SELECT * FROM import_job WHERE id = :id")
    fun observe(id: String): Flow<ImportJobEntity?>

    /** Waiting for the worker, oldest first. FETCHING is here for a run the system ended. */
    @Query("SELECT * FROM import_job WHERE status IN ('QUEUED', 'WAITING_NETWORK', 'FETCHING', 'WAITING_AI_QUOTA') ORDER BY createdAt")
    suspend fun unfinished(): List<ImportJobEntity>

    /** The recipes made from a cookbook's checklist. */
    @Query("SELECT * FROM import_job WHERE parentJobId = :id ORDER BY createdAt")
    suspend fun children(id: String): List<ImportJobEntity>

    @Query("SELECT id FROM import_job WHERE status = 'DISCARDED' AND draftJson IS NOT NULL")
    suspend fun discardedWithDrafts(): List<String>

    /** Imports not yet saved that still choose their picture from the PDF kept as [source] (Phase 8.11). */
    @Query("SELECT COUNT(*) FROM import_job WHERE status != 'SAVED' AND draftJson LIKE '%' || :source || '%'")
    suspend fun usingPdf(source: String): Int

    @Query("SELECT * FROM import_job WHERE findingSince >= :since ORDER BY findingSince DESC LIMIT 1")
    suspend fun findingSince(since: Long): ImportJobEntity?

    @Upsert
    suspend fun upsert(job: ImportJobEntity)

    /** The newest entry of [kind], finished or not: Settings › Imports says how the last video search went. */
    @Query("SELECT * FROM import_job WHERE kind = :kind ORDER BY createdAt DESC LIMIT 1")
    fun observeLatest(kind: ImportKind): Flow<ImportJobEntity?>

    @Query("SELECT id, sourceUrl FROM recipe WHERE sourceUrl IS NOT NULL")
    suspend fun recipesWithLinks(): List<RecipeLink>

    /** Cookbook names in the library, most recently changed first. */
    @Query("SELECT cookbookTitle FROM recipe WHERE cookbookTitle IS NOT NULL AND cookbookTitle != '' GROUP BY cookbookTitle ORDER BY MAX(updatedAt) DESC LIMIT :limit")
    suspend fun recentCookbooks(limit: Int): List<String>

    @Query("SELECT id, title FROM recipe")
    suspend fun recipeTitles(): List<RecipeTitle>

    @Query("SELECT originalText FROM recipe_ingredient WHERE recipeId = :id")
    suspend fun ingredientLines(id: String): List<String>
}
