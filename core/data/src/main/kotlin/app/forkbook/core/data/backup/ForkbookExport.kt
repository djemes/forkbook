package app.forkbook.core.data.backup

import app.forkbook.core.data.db.AiProfileEntity
import app.forkbook.core.data.db.AisleMemoryEntity
import app.forkbook.core.data.db.FoodCacheEntity
import app.forkbook.core.data.db.IngredientEntity
import app.forkbook.core.data.db.MatchMemoryEntity
import app.forkbook.core.data.db.RecipeEntity
import app.forkbook.core.data.db.RecipeTagEntity
import app.forkbook.core.data.db.ShoppingItemEntity
import app.forkbook.core.data.db.StepEntity
import app.forkbook.core.data.db.TagEntity
import app.forkbook.core.data.db.UsageRecordEntity
import app.forkbook.core.data.settings.AppSettings
import kotlinx.serialization.Serializable

/**
 * `forkbook.json` inside a backup, as Forkcast's export (JSON Schema in `core/data/schemas/export/forkbook-export-v1.json`).
 * Field names mirror the Room entities. What a backup holds (owner, 2026-11-02): recipes with their lines, steps and tags,
 * the foods they use, confirmed ingredient matches, the shopping list, AI services and usage, and settings. Not in it:
 * timers, the AI answer cache and imports. No secrets: keys travel in the backup's own `secrets.json`, and
 * [AppSettings] holds none. Readers ignore unknown fields.
 */
@Serializable
data class ForkbookExport(
    val schemaVersion: Int = SCHEMA_VERSION,
    val app: String = APP,
    val appVersion: String,
    val exportedAt: String,
    val timeZone: String,
    val recipes: List<RecipeEntity> = emptyList(),
    val ingredients: List<IngredientEntity> = emptyList(),
    val steps: List<StepEntity> = emptyList(),
    val tags: List<TagEntity> = emptyList(),
    val recipeTags: List<RecipeTagEntity> = emptyList(),
    /** The food snapshots recipes and matches use (rule 12): restored as they were, never recalculated. */
    val foods: List<FoodCacheEntity> = emptyList(),
    val matchMemory: List<MatchMemoryEntity> = emptyList(),
    val shoppingItems: List<ShoppingItemEntity> = emptyList(),
    val aisleMemory: List<AisleMemoryEntity> = emptyList(),
    val aiProfiles: List<AiProfileEntity> = emptyList(),
    val usageRecords: List<UsageRecordEntity> = emptyList(),
    val settings: AppSettings? = null,
) {
    companion object {
        const val APP = "Forkbook"

        /** v1 is the first format (Phase 7.2, user database v10). */
        const val SCHEMA_VERSION = 1

        /** The oldest export this version restores: its own and the one before it, once there is one (rule 15). */
        const val OLDEST_IMPORTED = 1
    }
}
