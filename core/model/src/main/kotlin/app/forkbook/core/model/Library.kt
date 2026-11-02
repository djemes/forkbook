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
)

/** Search text, filters and sort for the Library (LIB-4, LIB-5). */
data class LibraryQuery(
    val text: String = "",
    val filters: LibraryFilters = LibraryFilters(),
    val sort: LibrarySort = LibrarySort.RECENTLY_ADDED,
    /** What Ask's words mean without a number (Settings › Meal targets). */
    val words: MealTargetWords = MealTargetWords(),
)

data class LibraryFilters(
    val favoritesOnly: Boolean = false,
    val cuisine: String? = null,
    val tagIds: Set<String> = emptySet(),
    /** Total time at most this many minutes (15, 30 or 60 in the UI). */
    val maxTotalMin: Int? = null,
    val origins: Set<Origin> = emptySet(),
    val neverCooked: Boolean = false,
    /** Per-serving calories and protein, and "has complete nutrition" (Phase 2). */
    val nutrition: NutritionFilters = NutritionFilters(),
) {
    val activeCount: Int
        get() = listOf(
            favoritesOnly,
            cuisine != null,
            tagIds.isNotEmpty(),
            maxTotalMin != null,
            origins.isNotEmpty(),
            neverCooked,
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
