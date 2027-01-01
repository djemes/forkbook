package app.forkbook.core.data.backup

import app.forkbook.core.data.db.AiProfileEntity
import app.forkbook.core.data.db.AisleMemoryEntity
import app.forkbook.core.data.db.FixedMealEntity
import app.forkbook.core.data.db.FoodCacheEntity
import app.forkbook.core.data.db.IngredientEntity
import app.forkbook.core.data.db.MatchMemoryEntity
import app.forkbook.core.data.db.MealSlotEntity
import app.forkbook.core.data.db.PlanCookEntity
import app.forkbook.core.data.db.PlanEntryEntity
import app.forkbook.core.data.db.RecipeEntity
import app.forkbook.core.data.db.RecipeTagEntity
import app.forkbook.core.data.db.ShoppingItemEntity
import app.forkbook.core.data.db.ShoppingNameRuleEntity
import app.forkbook.core.data.db.StepEntity
import app.forkbook.core.data.db.TagEntity
import app.forkbook.core.data.db.TasteRuleEntity
import app.forkbook.core.data.db.TasteSignalEntity
import app.forkbook.core.data.db.UsageRecordEntity
import app.forkbook.core.data.settings.AppSettings
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/**
 * `forkbook.json` inside a backup, as Forkcast's export (JSON Schema in `core/data/schemas/export/forkbook-export-v6.json`).
 * Field names mirror the Room entities. What a backup holds (owner, 2026-11-02): recipes with their lines, steps and tags,
 * the foods they use, confirmed ingredient matches, the shopping list, AI services and usage, and settings; since
 * schema 2 (Phase 8.12) also recipes waiting for review in Imports, the app's language and the heading hint's Keep
 * answers. Not in it: timers, the AI answer cache and imports still being read. No secrets: keys travel in the backup's
 * own `secrets.json`, and [AppSettings] holds none. Readers ignore unknown fields.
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
    /** The shopping list's Merge and Split by name (schema 3). */
    val shoppingNameRules: List<ShoppingNameRuleEntity> = emptyList(),
    val aiProfiles: List<AiProfileEntity> = emptyList(),
    val usageRecords: List<UsageRecordEntity> = emptyList(),
    val settings: AppSettings? = null,
    /** Recipes waiting for review in Imports, with their pictures in the zip (schema 2). */
    val imports: List<ReviewImport> = emptyList(),
    /** Settings › Language (schema 2); null in a file that doesn't say, so nothing changes. Applied by a Replace. */
    val appLanguage: LanguageChoice? = null,
    /** Ingredient lines kept as lines on the heading hint, "recipeId/ingredientId" (schema 2); null when the file doesn't say. */
    val keptHeadings: List<String>? = null,
    /** Recipes cooked and rated, for meal suggestions (schema 4). */
    val tasteSignals: List<TasteSignalEntity> = emptyList(),
    /** Meal planning (schema 5): which meals are planned, fixed meals, what's cooked when, and the meals themselves. */
    val mealSlots: List<MealSlotEntity> = emptyList(),
    val fixedMeals: List<FixedMealEntity> = emptyList(),
    val planCooks: List<PlanCookEntity> = emptyList(),
    val planEntries: List<PlanEntryEntity> = emptyList(),
    /** What the user likes, doesn't like and never uses (schema 6). */
    val tasteRules: List<TasteRuleEntity> = emptyList(),
) {
    companion object {
        const val APP = "Forkbook"

        /**
         * v1 is the first format (Phase 7.2, user database v10); v2 adds [imports], [appLanguage] and [keptHeadings]
         * (Phase 8.12); v3 is recipe format 2 (Phase 8.17, user database v14): an ingredient line's parts, a recipe's
         * yield in parts and unit system, a step's timer, the Household aisle, what each shopping item buys and
         * [shoppingNameRules]; v4 adds a recipe's rating and [tasteSignals] (Phase 10.1, user database v15);
         * v5 adds the meal plan ([mealSlots], [fixedMeals], [planCooks], [planEntries]) and which planned cook a shopping
         * item is for (Phase 10.2, user database v16); v6 adds [tasteRules] (Phase 10.4, user database v17).
         */
        const val SCHEMA_VERSION = 6

        /** The oldest export this version restores: its own and the ones before it (rule 15). */
        const val OLDEST_IMPORTED = 1

        /**
         * The first schema whose recipes this version restores. Recipes before it are in the betas' format and stay out,
         * with what hangs on them (the clean break, owner 2026-11-10); the rest of such a file restores as before.
         */
        const val RECIPES_FROM = 3

        /**
         * What a recipe file says it is. A recipe itself hasn't changed since schema 3, and a file shared from this version
         * must still open in 1.0, which refuses a number newer than its own.
         */
        const val RECIPE_FILE_SCHEMA = 3
    }
}

/** Settings › Language: [tag] is a language tag ("pt-BR"), or null to follow the device. */
@Serializable
data class LanguageChoice(val tag: String?)

/**
 * A recipe waiting for review in Imports (`import_job` with status READY_FOR_REVIEW, schema 2). [kind], [platform] and
 * [aiStep] are enum names, read leniently as the database does; [draft] is the found recipe, and a draft this version
 * can't read leaves its row out. Its picture, `draft.coverPath`, travels in the zip's `images/` with the recipes' covers.
 * A PDF kept for choosing a picture never travels, so such a draft arrives saying its picture couldn't be had.
 */
@Serializable
data class ReviewImport(
    val id: String,
    val createdAt: Long,
    val kind: String,
    val input: String,
    val platform: String? = null,
    val bookTitle: String? = null,
    val aiStep: String? = null,
    val aiInput: String? = null,
    val draft: JsonObject,
)
