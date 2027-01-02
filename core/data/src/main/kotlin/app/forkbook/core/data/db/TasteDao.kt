package app.forkbook.core.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** What's known about the user's taste (PLAN-16, PLAN-19), and the swaps and skips it's learned from. */
@Dao
interface TasteDao {
    @Query("SELECT * FROM taste_rule ORDER BY updatedAt, id")
    fun observeRules(): Flow<List<TasteRuleEntity>>

    @Query("SELECT * FROM taste_rule ORDER BY updatedAt, id")
    suspend fun rules(): List<TasteRuleEntity>

    @Upsert
    suspend fun upsertRules(rows: List<TasteRuleEntity>)

    @Query("DELETE FROM taste_rule WHERE id IN (:ids)")
    suspend fun deleteRules(ids: List<String>)

    /** What the plan says about taste, without ratings and what was cooked: those belong to their recipe. */
    @Query("SELECT * FROM taste_signal WHERE kind IN ('SWAPPED', 'SKIPPED', 'CHOSEN') ORDER BY at, id")
    fun observePlanSignals(): Flow<List<TasteSignalEntity>>

    @Query("SELECT * FROM taste_signal WHERE kind IN ('SWAPPED', 'SKIPPED', 'CHOSEN') ORDER BY at, id")
    suspend fun planSignals(): List<TasteSignalEntity>

    @Upsert
    suspend fun upsertSignals(rows: List<TasteSignalEntity>)

    @Query("DELETE FROM taste_signal WHERE id IN (:ids)")
    suspend fun deleteSignals(ids: List<String>)
}
