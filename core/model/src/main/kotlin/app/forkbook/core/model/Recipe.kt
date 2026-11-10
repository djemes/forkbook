package app.forkbook.core.model

/**
 * A recipe with everything the detail and editor screens need (LIB-1).
 * IDs are UUID strings and times are epoch ms (planning/ARCHITECTURE.md §3). User text stays as entered.
 */
data class Recipe(
    val id: String,
    val title: String,
    val description: String? = null,
    val coverImagePath: String? = null,
    val servings: Double = 1.0,
    /** [servings] is a guess ([ESTIMATED_SERVINGS]) because the source didn't say. Only the editor clears it. */
    val servingsEstimated: Boolean = false,
    /** "Save as default servings": the recipe page and cooking mode open at this. Null is [servings]. The text stays as written. */
    val preferredServings: Double? = null,
    val yieldText: String? = null,
    val prepMin: Int? = null,
    val cookMin: Int? = null,
    /** Shown total. Computed from prep + cook unless [totalMinIsManual]. */
    val totalMin: Int? = null,
    val totalMinIsManual: Boolean = false,
    val cookedWeightG: Double? = null,
    val cuisine: String? = null,
    val notes: String? = null,
    /** BCP-47 tag of the language the recipe is written in, when known. */
    val language: String? = null,
    /** Set by the system, never edited by the user (LIB-3). */
    val origin: Origin = Origin.MANUAL,
    val source: RecipeSource = RecipeSource(),
    /**
     * The recipe's own video (Phase 8.15): a YouTube or Vimeo link, a video file's, or any page's. Played from where it
     * is, never downloaded. Null when the recipe has none.
     */
    val videoUrl: String? = null,
    /** The recipe this one was adapted or duplicated from. */
    val parentRecipeId: String? = null,
    /** Cookbook imports are personal: never sent anywhere public (LIB-7). */
    val personalOnly: Boolean = false,
    /** The source's own nutrition numbers, kept apart from calculated ones. Raw JSON. */
    val statedNutritionJson: String? = null,
    val isFavorite: Boolean = false,
    /** "Pin to top" (LIB-13): null when not pinned. */
    val pinOrder: Long? = null,
    val isDraft: Boolean = false,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val lastCookedAt: Long? = null,
    val timesCooked: Int = 0,
    /** "Change group" (LIB-12): only a correction is stored; the groups are worked out by rules. */
    val groupCorrection: GroupCorrection = GroupCorrection(),
    val ingredients: List<Ingredient> = emptyList(),
    val steps: List<Step> = emptyList(),
    val tags: List<Tag> = emptyList(),
) {
    /** Where the recipe page and cooking mode open. */
    val openingServings: Double get() = preferredServings ?: servings

    companion object {
        /** What a recipe makes when nobody says: a family meal, marked as an estimate (owner, 2026-11-01). */
        const val ESTIMATED_SERVINGS = 4.0
    }
}

/** Where a recipe was taken from. All fields are optional. */
data class RecipeSource(
    val platform: SourcePlatform? = null,
    val url: String? = null,
    val name: String? = null,
    val author: String? = null,
    val cookbookTitle: String? = null,
    val cookbookPage: String? = null,
)

/**
 * One ingredient line. [originalText] is exactly what was written and is always kept.
 * The parsed and resolved fields are filled by the ingredient pipeline (Phase 2); until then they're null.
 */
data class Ingredient(
    val id: String,
    val originalText: String,
    /** Group heading this line sits under, e.g. "For the sauce". */
    val groupLabel: String? = null,
    val name: String = originalText,
    val quantity: Double? = null,
    val quantityMax: Double? = null,
    /** Canonical unit name, once the parser exists (Phase 2). */
    val unit: String? = null,
    val unitRaw: String? = null,
    val preparation: String? = null,
    val isOptional: Boolean = false,
    val notCounted: Boolean = false,
    val grams: Double? = null,
    val gramsSource: GramsSource? = null,
    val foodId: String? = null,
    val matchStatus: MatchStatus? = null,
    val matchConfidence: Double? = null,
    /**
     * An AI's food name and gram estimate from the import (NUT-3), used when the line is first matched and only when
     * the food database and the rules can't do it. Not stored: once matched, the food and weight are.
     */
    val aiName: String? = null,
    val aiQuery: String? = null,
    val aiGrams: Double? = null,
)

/** One step. Timers and ingredient links are derived from [text] at runtime, never stored. */
data class Step(
    val id: String,
    val text: String,
    /** Section heading this step sits under, e.g. "Make the dough". */
    val sectionLabel: String? = null,
)

data class Tag(
    val id: String,
    val name: String,
    val kind: TagKind = TagKind.TAG,
)

/** Stored by enum name, so never rename an entry; add new ones at the end. */
enum class TagKind { CATEGORY, TAG, COURSE, DIET }

/** Where an ingredient's gram amount came from. Stored by enum name. */
enum class GramsSource { STATED, USDA_PORTION, DENSITY, AI_ESTIMATE, USER }

/** How an ingredient was matched to a food. Stored by enum name. */
enum class MatchStatus { MATCHED, ESTIMATED_AMOUNT, UNMATCHED, NOT_COUNTED }
