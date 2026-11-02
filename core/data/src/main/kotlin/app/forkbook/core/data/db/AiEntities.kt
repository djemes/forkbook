package app.forkbook.core.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.TypeConverter
import androidx.room.Upsert
import app.forkbook.core.model.ProviderId
import app.forkbook.core.model.TierLabel
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

/** An entry in Settings › AI services' "Use in this order" list, as in Forkcast. The key is stored encrypted elsewhere. */
@Serializable
@Entity(tableName = "ai_profile", indices = [Index("sortOrder")])
data class AiProfileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val provider: ProviderId,
    val model: String,
    val baseUrl: String?,
    val tierLabel: TierLabel,
    val sortOrder: Int,
    val enabled: Boolean,
    val needsAttention: Boolean,
    val cooldownUntil: Long?,
    val createdAt: Long,
    val updatedAt: Long,
    /** Deleted, kept for Undo; never shown or used again. */
    val deletedAt: Long? = null,
)

/** Requests and tokens per profile per day (the Pacific day for Gemini), as in Forkcast. Monthly totals are sums. */
@Serializable
@Entity(tableName = "usage_record", indices = [Index("day"), Index(value = ["day", "profileId", "model"], unique = true)])
data class UsageRecordEntity(
    @PrimaryKey val id: String,
    /** ISO date, "2026-11-01". */
    val day: String,
    val profileId: String,
    val provider: ProviderId,
    val model: String,
    val requests: Int,
    /** Of which answered a task (Test presses are requests too). */
    val answers: Int,
    val rateLimited: Int,
    val failures: Int,
    val inputTokens: Long,
    val outputTokens: Long,
    val createdAt: Long,
    val updatedAt: Long,
)

/**
 * An AI answer kept so the same request never costs twice (planning/ARCHITECTURE.md §6): keyed by the task, its
 * prompt version and a hash of the exact text sent. Holds the model's JSON answer, never a key.
 */
@Entity(tableName = "ai_result_cache", indices = [Index("createdAt")])
data class AiResultCacheEntity(
    @PrimaryKey val key: String,
    val taskId: String,
    val promptVersion: String,
    val json: String,
    val model: String,
    val createdAt: Long,
)

@Dao
interface AiDao {
    // ---- Profiles

    @Query("SELECT * FROM ai_profile WHERE deletedAt IS NULL ORDER BY sortOrder")
    fun observeProfiles(): Flow<List<AiProfileEntity>>

    @Query("SELECT * FROM ai_profile WHERE deletedAt IS NULL ORDER BY sortOrder")
    suspend fun profiles(): List<AiProfileEntity>

    @Query("SELECT * FROM ai_profile WHERE id = :id")
    suspend fun profile(id: String): AiProfileEntity?

    @Upsert
    suspend fun upsertProfile(p: AiProfileEntity)

    @Upsert
    suspend fun upsertProfiles(p: List<AiProfileEntity>)

    @Query("UPDATE ai_profile SET cooldownUntil = :until, updatedAt = :now WHERE id = :id")
    suspend fun setCooldown(id: String, until: Long?, now: Long)

    @Query("UPDATE ai_profile SET needsAttention = :value, updatedAt = :now WHERE id = :id")
    suspend fun setNeedsAttention(id: String, value: Boolean, now: Long)

    // ---- Usage

    @Query("SELECT * FROM usage_record WHERE day = :day AND profileId = :profileId AND model = :model")
    suspend fun usage(day: String, profileId: String, model: String): UsageRecordEntity?

    @Upsert
    suspend fun upsertUsage(u: UsageRecordEntity)

    /** ISO dates sort as text. */
    @Query("SELECT * FROM usage_record WHERE day >= :from AND day <= :to")
    fun observeUsage(from: String, to: String): Flow<List<UsageRecordEntity>>

    // ---- Answers kept

    @Query("SELECT * FROM ai_result_cache WHERE `key` = :key")
    suspend fun cached(key: String): AiResultCacheEntity?

    @Upsert
    suspend fun putCached(entry: AiResultCacheEntity)

    @Query("DELETE FROM ai_result_cache WHERE createdAt < :before")
    suspend fun dropCachedBefore(before: Long)
}

/** AI enums (v6), stored by name like the rest. An unknown service reads as an OpenAI-compatible one, which asks for nothing by itself. */
class AiConverters {
    @TypeConverter fun fromProvider(value: ProviderId): String = value.name

    @TypeConverter fun toProvider(value: String): ProviderId = ProviderId.entries.firstOrNull { it.name == value } ?: ProviderId.OPENAI_COMPAT

    @TypeConverter fun fromTier(value: TierLabel): String = value.name

    @TypeConverter fun toTier(value: String): TierLabel = TierLabel.entries.firstOrNull { it.name == value } ?: TierLabel.UNKNOWN
}
