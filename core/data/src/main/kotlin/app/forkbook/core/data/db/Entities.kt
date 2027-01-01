package app.forkbook.core.data.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.FtsOptions
import androidx.room.Index
import androidx.room.Junction
import androidx.room.PrimaryKey
import androidx.room.Relation
import app.forkbook.core.model.AiStep
import app.forkbook.core.model.GramsSource
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.ImportPhase
import app.forkbook.core.model.ImportProblem
import app.forkbook.core.model.ImportStatus
import app.forkbook.core.model.MatchStatus
import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.Origin
import app.forkbook.core.model.Rating
import app.forkbook.core.model.SourcePlatform
import app.forkbook.core.model.TagKind
import app.forkbook.core.model.TasteKind
import app.forkbook.core.model.TasteOrigin
import app.forkbook.core.model.TasteRule
import app.forkbook.core.model.TasteSignalKind
import app.forkbook.core.model.TasteState
import app.forkbook.core.model.TasteSubject
import app.forkbook.core.model.TimerState
import kotlinx.serialization.Serializable

// Tables of the user database (planning/ARCHITECTURE.md §3.1). Enums are stored by name.

@Serializable
@Entity(
    tableName = "recipe",
    indices = [Index("createdAt"), Index("lastCookedAt"), Index("isFavorite")],
)
data class RecipeEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String?,
    val coverImagePath: String?,
    val servings: Double,
    val yieldText: String?,
    val prepMin: Int?,
    val cookMin: Int?,
    val totalMin: Int?,
    val totalMinIsManual: Boolean,
    val cookedWeightG: Double?,
    val cuisine: String?,
    val notes: String?,
    val language: String?,
    val origin: Origin,
    val sourcePlatform: SourcePlatform?,
    val sourceUrl: String?,
    val sourceName: String?,
    val sourceAuthor: String?,
    val cookbookTitle: String?,
    val cookbookPage: String?,
    val parentRecipeId: String?,
    val personalOnly: Boolean,
    val statedNutritionJson: String?,
    val isFavorite: Boolean,
    val isDraft: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val lastCookedAt: Long?,
    val timesCooked: Int,
    /**
     * Calculated per serving when the recipe was last saved (v2), so the Library can filter by it (LIB-5).
     * A lower bound when [nutritionStatus] is PARTIAL; null when unavailable.
     */
    @ColumnInfo(defaultValue = "NULL") val kcalPerServing: Double? = null,
    @ColumnInfo(defaultValue = "NULL") val proteinGPerServing: Double? = null,
    /** Null until the recipe's nutrition has been calculated once (rows from v1). */
    @ColumnInfo(defaultValue = "NULL") val nutritionStatus: NutritionStatus? = null,
    /** v5 (Phase 4.6): [servings] is a guess because the source didn't say. */
    @ColumnInfo(defaultValue = "0") val servingsEstimated: Boolean = false,
    /** v5 (Phase 4.6): "Save as default servings". Null is [servings]. */
    @ColumnInfo(defaultValue = "NULL") val preferredServings: Double? = null,
    /** v9 (Phase 6.1): carbs and fat per serving, for the Ask bar's limits. Lower bounds when PARTIAL, as kcal. */
    @ColumnInfo(defaultValue = "NULL") val carbsGPerServing: Double? = null,
    @ColumnInfo(defaultValue = "NULL") val fatGPerServing: Double? = null,
    /**
     * v11 (Phase 8.5, LIB-12): the user's "Change group", by [CuisineGroup.id][app.forkbook.core.model.CuisineGroup.id]
     * and [TypeGroup.id][app.forkbook.core.model.TypeGroup.id]. Null is Automatic; the groups themselves are never stored.
     */
    @ColumnInfo(defaultValue = "NULL") val groupCuisine: String? = null,
    @ColumnInfo(defaultValue = "NULL") val groupType: String? = null,
    /**
     * v12 (Phase 8.13, LIB-13): "Pin to top". Null is not pinned; pinned recipes show smallest first. Like [isFavorite],
     * changing it doesn't touch [updatedAt], and recipe files never carry it.
     */
    @ColumnInfo(defaultValue = "NULL") val pinOrder: Long? = null,
    /** v13 (Phase 8.15): the recipe's video link, played from where it is. Null when it has none. */
    @ColumnInfo(defaultValue = "NULL") val videoUrl: String? = null,
    /** v14 (Phase 8.17, format 2): what it makes in parts, 24 and "cookies", beside [yieldText]. */
    @ColumnInfo(defaultValue = "NULL") val yieldAmount: Double? = null,
    @ColumnInfo(defaultValue = "NULL") val yieldLabel: String? = null,
    /** v14: how the source wrote its amounts, a [UnitSystem][app.forkbook.core.model.UnitSystem] name (US or METRIC), or null. */
    @ColumnInfo(defaultValue = "NULL") val unitSystem: String? = null,
    /**
     * v15 (Phase 10.1, LIB-9): "Loved it", "Liked it" or "Not again". Like [isFavorite], changing it doesn't touch
     * [updatedAt], and recipe files never carry it.
     */
    @ColumnInfo(defaultValue = "NULL") val rating: Rating? = null,
)

@Serializable
@Entity(
    tableName = "recipe_ingredient",
    foreignKeys = [ForeignKey(entity = RecipeEntity::class, parentColumns = ["id"], childColumns = ["recipeId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("recipeId")],
)
data class IngredientEntity(
    @PrimaryKey val id: String,
    val recipeId: String,
    val position: Int,
    val groupLabel: String?,
    val originalText: String,
    val quantity: Double?,
    val quantityMax: Double?,
    val unit: String?,
    val unitRaw: String?,
    val name: String,
    val preparation: String?,
    val isOptional: Boolean,
    val notCounted: Boolean,
    val grams: Double?,
    val gramsSource: GramsSource?,
    val foodId: String?,
    val matchStatus: MatchStatus?,
    val matchConfidence: Double?,
    /**
     * v14 (Phase 8.17, format 2): the line's parts beyond the amount. [canonicalName] is null until a line is split.
     * [alternativesJson] is a JSON list of strings; [aisle] an [Aisle][app.forkbook.core.model.Aisle] name; [buyUnit] a
     * [MeasureUnit][app.forkbook.core.model.MeasureUnit] name, like [unit].
     */
    @ColumnInfo(defaultValue = "NULL") val canonicalName: String? = null,
    @ColumnInfo(defaultValue = "NULL") val note: String? = null,
    @ColumnInfo(defaultValue = "NULL") val alternativesJson: String? = null,
    @ColumnInfo(defaultValue = "NULL") val aisle: String? = null,
    @ColumnInfo(defaultValue = "NULL") val buyName: String? = null,
    @ColumnInfo(defaultValue = "NULL") val buyQuantity: Double? = null,
    @ColumnInfo(defaultValue = "NULL") val buyUnit: String? = null,
    @ColumnInfo(defaultValue = "0") val buyIsEstimate: Boolean = false,
    /** v14: "to taste", which never scales. Such a line is also [notCounted]. */
    @ColumnInfo(defaultValue = "0") val toTaste: Boolean = false,
)

@Serializable
@Entity(
    tableName = "recipe_step",
    foreignKeys = [ForeignKey(entity = RecipeEntity::class, parentColumns = ["id"], childColumns = ["recipeId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("recipeId")],
)
data class StepEntity(
    @PrimaryKey val id: String,
    val recipeId: String,
    val position: Int,
    val sectionLabel: String?,
    val text: String,
    /** v14 (Phase 8.17, format 2): a timer the source gives for a step whose words name no time. */
    @ColumnInfo(defaultValue = "NULL") val timerSeconds: Int? = null,
)

@Serializable
@Entity(tableName = "tag", indices = [Index(value = ["name", "kind"], unique = true)])
data class TagEntity(
    @PrimaryKey val id: String,
    val name: String,
    val kind: TagKind,
)

@Serializable
@Entity(
    tableName = "recipe_tag",
    primaryKeys = ["recipeId", "tagId"],
    foreignKeys = [
        ForeignKey(entity = RecipeEntity::class, parentColumns = ["id"], childColumns = ["recipeId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = TagEntity::class, parentColumns = ["id"], childColumns = ["tagId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("tagId")],
)
data class RecipeTagEntity(
    val recipeId: String,
    val tagId: String,
)

/**
 * Foods used by recipes, snapshotted so nutrition doesn't change under the user. Filled from Phase 2;
 * the table exists now so that phase starts from a stable schema.
 */
@Serializable
@Entity(tableName = "food_cache", indices = [Index(value = ["source", "sourceId"], unique = true)])
data class FoodCacheEntity(
    @PrimaryKey val id: String,
    val source: String,
    val sourceId: String,
    val name: String,
    val brand: String?,
    val nutrientsPer100gJson: String,
    val portionsJson: String,
    val fetchedAt: Long,
)

/**
 * The food a normalized ingredient name was matched to, chosen or confirmed by the user (NUT-3), like
 * Forkcast's AI match cache. [foodId] is a `food_cache` id (`USDA_BUNDLED:170000`). Added in v2.
 */
@Serializable
@Entity(tableName = "ingredient_match_memory")
data class MatchMemoryEntity(
    @PrimaryKey val key: String,
    val foodId: String,
    val updatedAt: Long,
)

/**
 * Full-text index of a recipe (LIB-4). Several tables feed one row, so the repository rewrites it in the
 * same transaction as every recipe write, instead of triggers. unicode61 folds case and diacritics.
 */
@Fts4(tokenizer = FtsOptions.TOKENIZER_UNICODE61, notIndexed = ["recipeId"])
@Entity(tableName = "recipe_fts")
data class RecipeFtsEntity(
    val recipeId: String,
    val title: String,
    val description: String,
    val ingredients: String,
    val tags: String,
    val cuisine: String,
    val notes: String,
)

/** Library row: just the columns a list or grid item shows. */
data class RecipeSummaryRow(
    val id: String,
    val title: String,
    val coverImagePath: String?,
    val origin: Origin,
    val sourcePlatform: SourcePlatform?,
    val isFavorite: Boolean,
    val personalOnly: Boolean,
    val totalMin: Int?,
    val servings: Double,
    val cuisine: String?,
    val createdAt: Long,
    val lastCookedAt: Long?,
    val kcalPerServing: Double?,
    val proteinGPerServing: Double?,
    val carbsGPerServing: Double?,
    val fatGPerServing: Double?,
    val nutritionStatus: NutritionStatus?,
    val parentRecipeId: String?,
    val pinOrder: Long?,
    val rating: Rating?,
    val preferredServings: Double?,
)

/**
 * v15 (Phase 10.1): something that says what the user likes, for meal suggestions: a recipe cooked or rated, and from the
 * meal plan, swapped, skipped or chosen. It stays on the phone and in backups, and outlives its recipe, so [recipeTitle]
 * is kept and [recipeId] isn't a foreign key. A recipe has one [RATED][TasteSignalKind.RATED] row, with
 * [ratedId] as its id and the rating's name in [value]; null there is a rating taken back.
 */
@Serializable
@Entity(tableName = "taste_signal", indices = [Index("recipeId"), Index("at")])
data class TasteSignalEntity(
    @PrimaryKey val id: String,
    val recipeId: String?,
    val recipeTitle: String,
    val kind: TasteSignalKind,
    val value: String?,
    /** Why a meal was swapped, when the user said. */
    val reason: String?,
    val at: Long,
) {
    companion object {
        /** One per recipe, the same on every phone, so the newest rating wins when backups are merged. */
        fun ratedId(recipeId: String) = "rated:$recipeId"
    }
}

/**
 * v17 (Phase 10.4): one thing known about the user's taste (PLAN-16, PLAN-19): a food, cuisine or type they like, don't
 * like or never use. [id] is [TasteRule.id], made from what it's about, so two phones hold the same one. It never says
 * that a food is an allergy.
 */
@Serializable
@Entity(tableName = "taste_rule")
data class TasteRuleEntity(
    @PrimaryKey val id: String,
    val kind: TasteKind,
    val subject: TasteSubject,
    val value: String,
    val origin: TasteOrigin,
    val state: TasteState,
    /** How many swaps it was learned from. */
    val evidence: Int?,
    val updatedAt: Long,
)

/** One ingredient line's words, for what a recipe is made of (PLAN-15). */
data class IngredientTextRow(val recipeId: String, val name: String, val originalText: String, val isOptional: Boolean)

/** A recipe's id and one ingredient's parsed name, for "similar to …" (DSC-2). */
data class IngredientNameRow(val recipeId: String, val name: String)

/** What the Library's groups read from a recipe row (LIB-12). A change to any of it places the recipe again. */
data class GroupSourceRow(
    val id: String,
    val title: String,
    val cuisine: String?,
    val description: String?,
    val updatedAt: Long,
    val groupCuisine: String?,
    val groupType: String?,
)

/** A recipe's id and one line of text: a step or a tag's name. */
data class RecipeTextRow(val recipeId: String, val text: String)

data class RecipeWithRows(
    @Embedded val recipe: RecipeEntity,
    @Relation(parentColumn = "id", entityColumn = "recipeId")
    val ingredients: List<IngredientEntity>,
    @Relation(parentColumn = "id", entityColumn = "recipeId")
    val steps: List<StepEntity>,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(RecipeTagEntity::class, parentColumn = "recipeId", entityColumn = "tagId"),
    )
    val tags: List<TagEntity>,
)

/** A running, paused, ringing or finished timer (planning/ARCHITECTURE.md §3.1, §8). Runtime state: backups leave it out. */
@Entity(tableName = "kitchen_timer", indices = [Index("state")])
data class KitchenTimerEntity(
    @PrimaryKey val id: String,
    val label: String,
    val recipeId: String?,
    val stepIndex: Int?,
    val durationMs: Long,
    val endsAt: Long?,
    val remainingMs: Long?,
    val state: TimerState,
)

/**
 * One entry in the Imports queue (planning/ARCHITECTURE.md §3.1). `candidatesJson` joins with cookbooks in Phase 5.3.
 * The AI fields (v7) follow Forkcast's `ai_estimate`: the attempt log, the run's start for the 25-hour cap, the step
 * being shown, and the user's "Retry now" and "Try with another service" for the next run.
 */
@Entity(tableName = "import_job", indices = [Index("status")])
data class ImportJobEntity(
    @PrimaryKey val id: String,
    val createdAt: Long,
    val kind: ImportKind,
    val input: String,
    val platform: SourcePlatform? = null,
    val status: ImportStatus,
    val draftJson: String? = null,
    val problem: ImportProblem? = null,
    val tries: Int = 0,
    val nextTryAt: Long? = null,
    /** "Find the full recipe" was opened at this time: the next shared link belongs to this post. */
    val findingSince: Long? = null,
    val linkedJobId: String? = null,
    val resultRecipeId: String? = null,
    val aiStep: AiStep? = null,
    /** The words to send for [aiStep]: a page's text, a caption, a paste. Kept so a retry needn't fetch again. */
    val aiInput: String? = null,
    /** The user's "Correct it". */
    val correction: String? = null,
    /** [app.forkbook.core.model.AttemptRecord]s as JSON, oldest first. */
    @ColumnInfo(defaultValue = "[]") val attemptsJson: String = "[]",
    val runStartedAt: Long? = null,
    val phase: ImportPhase? = null,
    val phaseSince: Long? = null,
    val activeService: String? = null,
    /** "Try with another service": the next run asks this one alone. */
    val onlyServiceId: String? = null,
    /** "Retry now": the next run ignores the services' pauses once. */
    @ColumnInfo(defaultValue = "0") val ignoreCooldown: Boolean = false,
    val aiError: String? = null,
    val aiErrorDetail: String? = null,
    val aiErrorService: String? = null,
    /** [app.forkbook.core.model.CookbookCandidate]s as JSON, once a cookbook's recipes are found (v8). */
    val candidatesJson: String? = null,
    /** The cookbook this recipe was found in. */
    val parentJobId: String? = null,
    val bookTitle: String? = null,
    @ColumnInfo(defaultValue = "0") val pagesRead: Int = 0,
    val pageCount: Int? = null,
)
