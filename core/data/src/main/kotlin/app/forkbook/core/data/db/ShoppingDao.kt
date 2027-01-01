package app.forkbook.core.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import app.forkbook.core.model.Aisle
import app.forkbook.core.model.MeasureUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

/**
 * One contribution to the shopping list (SHOP-1, SHOP-2; planning/ARCHITECTURE.md §3.1): a recipe line or a typed item.
 * [text] is the recipe's line as written, never converted (CLAUDE.md rule 13); [scale] is the servings it was added at
 * over the recipe's own, applied only when shown, with [grams] (the line's weight at the recipe's servings) for counted
 * fractions. An item typed or edited by the user has scale 1. [recipeTitle] keeps the recipe's chip after the recipe is
 * deleted. Since v14 (Phase 8.17) also what to buy, at the recipe's servings: [name] to [forName]; rows are merged from
 * these when the list is shown. A typed item from before v14 has none and is read from its text.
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
    @ColumnInfo(defaultValue = "NULL") val name: String? = null,
    @ColumnInfo(defaultValue = "NULL") val quantity: Double? = null,
    @ColumnInfo(defaultValue = "NULL") val quantityMax: Double? = null,
    @ColumnInfo(defaultValue = "NULL") val unit: MeasureUnit? = null,
    @ColumnInfo(defaultValue = "NULL") val aisle: Aisle? = null,
    @ColumnInfo(defaultValue = "0") val estimate: Boolean = false,
    @ColumnInfo(defaultValue = "NULL") val forName: String? = null,
    /** v16 (Phase 10.2): the planned cook it was added for, so the list can follow the plan. Null for anything else. */
    @ColumnInfo(defaultValue = "NULL") val cookId: String? = null,
)

/**
 * What the user said about a name on the shopping list (v14, Phase 8.17): Merge joins [key]'s rows into [mergeInto]'s,
 * Split keeps one name's contributions [apart]. Keys are the rows' name keys.
 */
@Serializable
@Entity(tableName = "shopping_name_rule")
data class ShoppingNameRuleEntity(
    @PrimaryKey val key: String,
    val mergeInto: String?,
    val apart: Boolean,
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

    @Query("SELECT * FROM shopping_item WHERE cookId IN (:cookIds)")
    suspend fun forCooks(cookIds: List<String>): List<ShoppingItemEntity>

    @Query("SELECT COALESCE(MAX(position), 0) FROM shopping_item")
    suspend fun lastPosition(): Long

    @Upsert
    suspend fun upsert(items: List<ShoppingItemEntity>)

    @Query("UPDATE shopping_item SET checked = :checked, updatedAt = :now WHERE id IN (:ids)")
    suspend fun setChecked(ids: List<String>, checked: Boolean, now: Long)

    @Query("SELECT COUNT(*) FROM shopping_item WHERE recipeId = :recipeId")
    suspend fun countForRecipe(recipeId: String): Int

    @Query("DELETE FROM shopping_item WHERE id IN (:ids)")
    suspend fun delete(ids: List<String>)

    @Query("SELECT * FROM shopping_aisle_memory")
    fun observeAisles(): Flow<List<AisleMemoryEntity>>

    @Upsert
    suspend fun rememberAisles(rows: List<AisleMemoryEntity>)

    @Query("SELECT * FROM shopping_name_rule")
    fun observeRules(): Flow<List<ShoppingNameRuleEntity>>

    @Query("SELECT * FROM shopping_name_rule")
    suspend fun rules(): List<ShoppingNameRuleEntity>

    @Upsert
    suspend fun upsertRules(rows: List<ShoppingNameRuleEntity>)

    @Query("DELETE FROM shopping_name_rule WHERE `key` IN (:keys)")
    suspend fun deleteRules(keys: List<String>)
}
