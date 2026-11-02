package app.forkbook.core.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import app.forkbook.core.model.Aisle
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

/**
 * One line on the shopping list (SHOP-1, SHOP-2; planning/ARCHITECTURE.md §3.1). [text] is the recipe's line as written,
 * never converted (CLAUDE.md rule 13); [scale] is the servings it was added at over the recipe's own, applied only when
 * shown, with [grams] (the line's weight at the recipe's servings) for counted fractions. An item typed or edited by the
 * user has scale 1. [recipeTitle] keeps the group's heading after the recipe is deleted.
 */
@Serializable
@Entity(tableName = "shopping_item", indices = [Index("position")])
data class ShoppingItemEntity(
    @PrimaryKey val id: String,
    val text: String,
    val scale: Double,
    val grams: Double?,
    val recipeId: String?,
    val recipeTitle: String?,
    val checked: Boolean,
    val position: Long,
    val createdAt: Long,
    val updatedAt: Long,
)

/** Where the user moved a food on the shopping list, by [Aisles.key][app.forkbook.core.domain.shopping.Aisles.key]: it wins over the rules' guess. */
@Serializable
@Entity(tableName = "shopping_aisle_memory")
data class AisleMemoryEntity(
    @PrimaryKey val key: String,
    val aisle: Aisle,
    val updatedAt: Long,
)

@Dao
interface ShoppingDao {
    @Query("SELECT * FROM shopping_item ORDER BY position")
    fun observe(): Flow<List<ShoppingItemEntity>>

    @Query("SELECT * FROM shopping_item ORDER BY position")
    suspend fun all(): List<ShoppingItemEntity>

    @Query("SELECT * FROM shopping_item WHERE id IN (:ids)")
    suspend fun items(ids: List<String>): List<ShoppingItemEntity>

    @Query("SELECT COALESCE(MAX(position), 0) FROM shopping_item")
    suspend fun lastPosition(): Long

    @Upsert
    suspend fun upsert(items: List<ShoppingItemEntity>)

    @Query("UPDATE shopping_item SET checked = :checked, updatedAt = :now WHERE id = :id")
    suspend fun setChecked(id: String, checked: Boolean, now: Long)

    @Query("DELETE FROM shopping_item WHERE id IN (:ids)")
    suspend fun delete(ids: List<String>)

    @Query("SELECT * FROM shopping_aisle_memory")
    fun observeAisles(): Flow<List<AisleMemoryEntity>>

    @Upsert
    suspend fun rememberAisles(rows: List<AisleMemoryEntity>)
}
