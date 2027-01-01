package app.forkbook.core.model

/** What a Library list row or grid card shows. */
data class RecipeSummary(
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
    /** Per serving, as last calculated: a lower bound when [nutritionStatus] is PARTIAL. */
    val kcalPerServing: Double? = null,
    val proteinGPerServing: Double? = null,
    val carbsGPerServing: Double? = null,
    val fatGPerServing: Double? = null,
    val nutritionStatus: NutritionStatus? = null,
    /** The recipe this was adapted or duplicated from. */
    val parentRecipeId: String? = null,
    /** "Pin to top" (LIB-13): null when not pinned; pinned recipes show smallest first. */
    val pinOrder: Long? = null,
    val rating: Rating? = null,
    val preferredServings: Double? = null,
) {
    val isPinned: Boolean get() = pinOrder != null

    /** What it's made at, as [Recipe.openingServings]. */
    val openingServings: Double get() = preferredServings ?: servings
}

/** Search text, filters and sort for the Library (LIB-4, LIB-5). */
data class LibraryQuery(
    val text: String = "",
    val filters: LibraryFilters = LibraryFilters(),
    val sort: LibrarySort = LibrarySort.RECENTLY_ADDED,
    /** What Ask's words mean without a number (Settings › Meal targets). */
    val words: MealTargetWords = MealTargetWords(),
    /** "Group by" (LIB-12): sections in the list. */
    val grouping: LibraryGrouping = LibraryGrouping.NONE,
) {
    /** Whether the Library needs each recipe's groups: for sections or a group filter. The Ask bar decides for itself. */
    val usesGroups: Boolean get() = grouping != LibraryGrouping.NONE || filters.cuisine != null || filters.type != null
}

data class LibraryFilters(
    val favoritesOnly: Boolean = false,
    /** The Library's groups (LIB-12), worked out from each recipe, not its cuisine field. */
    val cuisine: CuisineGroup? = null,
    val type: TypeGroup? = null,
    val tagIds: Set<String> = emptySet(),
    /** Total time at most this many minutes (15, 30 or 60 in the UI). */
    val maxTotalMin: Int? = null,
    val origins: Set<Origin> = emptySet(),
    val neverCooked: Boolean = false,
    /** Any of these ratings (LIB-9); empty is every recipe, rated or not. */
    val ratings: Set<Rating> = emptySet(),
    /** Per-serving calories and protein, and "has complete nutrition" (Phase 2). */
    val nutrition: NutritionFilters = NutritionFilters(),
) {
    val activeCount: Int
        get() = listOf(
            favoritesOnly,
            cuisine != null,
            type != null,
            tagIds.isNotEmpty(),
            maxTotalMin != null,
            origins.isNotEmpty(),
            neverCooked,
            ratings.isNotEmpty(),
        ).count { it } + nutrition.activeCount
}

data class NutritionFilters(
    val minKcalPerServing: Double? = null,
    val maxKcalPerServing: Double? = null,
    val minProteinGPerServing: Double? = null,
    val completeNutritionOnly: Boolean = false,
) {
    /** The calorie range counts as one filter. */
    val activeCount: Int
        get() = listOf(minKcalPerServing != null || maxKcalPerServing != null, minProteinGPerServing != null, completeNutritionOnly).count { it }
}

enum class LibrarySort { RECENTLY_ADDED, RECENTLY_COOKED, TITLE }

/** The Library as a list or a grid of cards. */
enum class LibraryLayout { LIST, GRID }
