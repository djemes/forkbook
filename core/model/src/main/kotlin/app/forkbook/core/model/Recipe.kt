package app.forkbook.core.model

import kotlinx.serialization.Serializable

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
    /**
     * What it makes when that isn't servings, in parts (format 2): 24 and "cookies". [yieldText] holds the same in
     * words, as written or put together from these.
     */
    val yieldAmount: Double? = null,
    val yieldLabel: String? = null,
    /** How the source wrote its amounts (format 2): [UnitSystem.US] or [UnitSystem.METRIC]; null when it doesn't say. */
    val unitSystem: UnitSystem? = null,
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
    /** What the user thought of it (LIB-9). Theirs alone: recipe files and copies never carry it. */
    val rating: Rating? = null,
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

/** "Loved it", "Liked it" or "Not again" (LIB-9), best first. Stored by name. */
enum class Rating { LOVED, LIKED, NOT_AGAIN }

/**
 * What a [taste signal][app.forkbook.core.model.TasteSignalKind] says happened (Phase 10). Stored by name. [SWAPPED],
 * [SKIPPED] and [CHOSEN] come from the meal plan.
 */
enum class TasteSignalKind { COOKED, RATED, SWAPPED, SKIPPED, CHOSEN }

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
 *
 * Format 2 (Phase 8.17): a line also has its parts, given by a recipe file or an AI chat, or split from the text by
 * rules. [canonicalName] is set once a line has them, and they stand until the line's text changes.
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
    /** What it is, lowercase and singular, with no brand or preparation ("garlic", "extra virgin olive oil"). Null: not split yet. */
    val canonicalName: String? = null,
    /** A remark that is neither the food nor how it's cut: "I like Lundberg White Jasmine Rice". */
    val note: String? = null,
    /** What can be used in its place, as written: "Greek yogurt". */
    val alternatives: List<String> = emptyList(),
    /** Where a shop keeps it, when the source or the rules say; the shopping list's own memory wins over it. */
    val aisle: Aisle? = null,
    /** What to buy when that isn't the ingredient itself: a lemon for lemon juice. */
    val buy: BuyItem? = null,
    /** "To taste": it has no amount to scale. Such a line is also [notCounted]. */
    val toTaste: Boolean = false,
    /**
     * An AI's food name and gram estimate from the import (NUT-3), used when the line is first matched and only when
     * the food database and the rules can't do it. Not stored: once matched, the food and weight are.
     */
    val aiName: String? = null,
    val aiQuery: String? = null,
    val aiGrams: Double? = null,
) {
    /** The line has its parts (format 2): they stand until its text changes. */
    val hasParts: Boolean get() = canonicalName != null

    /** The line's parts as format 2 gives them; null when it has none yet. */
    val parts: IngredientParts?
        get() = if (!hasParts) {
            null
        } else {
            IngredientParts(
                quantity = quantity,
                quantityMax = quantityMax,
                unit = unit?.let { u -> MeasureUnit.entries.firstOrNull { it.name == u } },
                name = canonicalName,
                preparation = preparation,
                note = note,
                optional = isOptional,
                toTaste = toTaste,
                alternatives = alternatives,
                aisle = aisle,
                buy = buy,
            )
        }

    /** This line with [parts] as its own. A line to taste or optional is left out of nutrition. */
    fun withParts(parts: IngredientParts): Ingredient = copy(
        quantity = parts.quantity,
        quantityMax = parts.quantityMax,
        unit = parts.unit?.name,
        canonicalName = parts.name,
        preparation = parts.preparation,
        note = parts.note,
        alternatives = parts.alternatives,
        aisle = parts.aisle,
        buy = parts.buy,
        isOptional = parts.optional,
        toTaste = parts.toTaste,
        notCounted = notCounted || parts.optional || parts.toTaste,
    )
}

/**
 * An ingredient line's parts as recipe format 2 gives them (Phase 8.17): from Forkbook's recipe JSON, or split from the
 * line by rules. Everything is optional; [name] is the canonical name. Kept in an import's draft beside the line's
 * text, so a field added here needs a default.
 */
@Serializable
data class IngredientParts(
    val quantity: Double? = null,
    val quantityMax: Double? = null,
    val unit: MeasureUnit? = null,
    val name: String? = null,
    val preparation: String? = null,
    val note: String? = null,
    val optional: Boolean = false,
    val toTaste: Boolean = false,
    val alternatives: List<String> = emptyList(),
    val aisle: Aisle? = null,
    val buy: BuyItem? = null,
)

/** One step. Timers and ingredient links are derived from [text] at runtime, never stored. */
data class Step(
    val id: String,
    val text: String,
    /** Section heading this step sits under, e.g. "Make the dough". */
    val sectionLabel: String? = null,
    /** A timer the source gives for a step whose words name no time (format 2). Times in [text] are still read from it. */
    val timerSeconds: Int? = null,
)

/**
 * What to buy for an ingredient that isn't bought as itself (format 2): 2 lemons for lemon juice. [unit] is null for a
 * count. [estimate]: the amount was worked out, not stated ("3 tbsp lemon juice" is about 1½ lemons).
 */
@Serializable
data class BuyItem(
    val name: String,
    val quantity: Double? = null,
    val unit: MeasureUnit? = null,
    val estimate: Boolean = false,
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
