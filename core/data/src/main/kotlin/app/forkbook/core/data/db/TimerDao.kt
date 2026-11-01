package app.forkbook.core.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface TimerDao {
    @Query("SELECT * FROM kitchen_timer")
    fun observe(): Flow<List<KitchenTimerEntity>>

    @Query("SELECT * FROM kitchen_timer")
    suspend fun all(): List<KitchenTimerEntity>

    @Query("SELECT * FROM kitchen_timer WHERE id = :id")
    suspend fun timer(id: String): KitchenTimerEntity?

    @Upsert
    suspend fun upsert(timer: KitchenTimerEntity)

    @Query("DELETE FROM kitchen_timer WHERE id = :id")
    suspend fun delete(id: String)

    /** The recipe a notification names. A timer outlives a deleted recipe; then it has no title. */
    @Query("SELECT title FROM recipe WHERE id = :id")
    suspend fun recipeTitle(id: String): String?
}
