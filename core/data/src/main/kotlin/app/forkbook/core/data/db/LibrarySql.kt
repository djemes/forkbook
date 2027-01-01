package app.forkbook.core.data.db

import androidx.sqlite.db.SimpleSQLiteQuery
import app.forkbook.core.domain.SearchQuery
import app.forkbook.core.model.LibraryQuery
import app.forkbook.core.model.LibrarySort
import app.forkbook.core.model.NutritionFilters
import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.Origin

/**
 * SQL for a Library query (LIB-4, LIB-5). User text only ever reaches SQLite as bound arguments, and the
 * search text goes through [SearchQuery.ftsMatch] first, so it can't carry FTS syntax either.
 */
object LibrarySql {

    data class Statement(val sql: String, val args: List<Any>) {
        fun toQuery() = SimpleSQLiteQuery(sql, args.toTypedArray())
    }

    internal const val COLUMNS =
        "id, title, coverImagePath, origin, sourcePlatform, isFavorite, personalOnly, totalMin, servings, cuisine, createdAt, lastCookedAt, " +
            "kcalPerServing, proteinGPerServing, carbsGPerServing, fatGPerServing, nutritionStatus, parentRecipeId, pinOrder, rating, " +
            "preferredServings"

    fun build(query: LibraryQuery): Statement {
        val where = mutableListOf("isDraft = 0")
        val args = mutableListOf<Any>()
        val f = query.filters

        SearchQuery.ftsMatch(query.text)?.let {
            where += "id IN (SELECT recipeId FROM recipe_fts WHERE recipe_fts MATCH ?)"
            args += it
        }
        if (f.favoritesOnly) where += "isFavorite = 1"
        // Cuisine and type are groups, worked out in Kotlin (LibraryRepository), not columns.
        // Every chosen tag must be on the recipe: filters narrow.
        f.tagIds.sorted().forEach {
            where += "id IN (SELECT recipeId FROM recipe_tag WHERE tagId = ?)"
            args += it
        }
        f.maxTotalMin?.let {
            where += "totalMin IS NOT NULL AND totalMin <= ?"
            args += it
        }
        if (f.origins.isNotEmpty()) {
            where += "origin IN (${f.origins.joinToString { "?" }})"
            args.addAll(f.origins.map { it.name }.sorted())
        }
        if (f.neverCooked) where += "timesCooked = 0"
        if (f.ratings.isNotEmpty()) {
            where += "rating IN (${f.ratings.joinToString { "?" }})"
            args.addAll(f.ratings.map { it.name }.sorted())
        }
        nutrition(f.nutrition, where, args)

        val order = when (query.sort) {
            LibrarySort.RECENTLY_ADDED -> "createdAt DESC, id"
            LibrarySort.RECENTLY_COOKED -> "lastCookedAt IS NULL, lastCookedAt DESC, createdAt DESC, id"
            // Rough order here; the repository re-sorts by the user's locale.
            LibrarySort.TITLE -> "title COLLATE NOCASE, id"
        }
        return Statement("SELECT $COLUMNS FROM recipe WHERE ${where.joinToString(" AND ")} ORDER BY $order", args)
    }

    /** The ids of recipes whose full text matches [match], an expression from [SearchQuery]. */
    fun ftsIds(match: String) = Statement("SELECT recipeId FROM recipe_fts WHERE recipe_fts MATCH ?", listOf(match))

    /** AI-adapted recipes, for "Fits with the lighter version" (DSC-2). */
    fun adapted() = Statement(
        "SELECT $COLUMNS FROM recipe WHERE isDraft = 0 AND origin = '${Origin.AI_ADAPTED.name}' AND parentRecipeId IS NOT NULL",
        emptyList(),
    )

    /**
     * Per-serving nutrition filters (LIB-5). A partial recipe's numbers are lower bounds ("at least"), so it
     * can pass a minimum but never a maximum: only fully calculated recipes are known to be under a limit.
     */
    private fun nutrition(n: NutritionFilters, where: MutableList<String>, args: MutableList<Any>) {
        val calculated = "nutritionStatus = '${NutritionStatus.CALCULATED.name}'"
        val known = "nutritionStatus IN ('${NutritionStatus.CALCULATED.name}', '${NutritionStatus.PARTIAL.name}')"
        n.minKcalPerServing?.let {
            where += "$known AND kcalPerServing >= ?"
            args += it
        }
        n.maxKcalPerServing?.let {
            where += "$calculated AND kcalPerServing <= ?"
            args += it
        }
        n.minProteinGPerServing?.let {
            where += "$known AND proteinGPerServing >= ?"
            args += it
        }
        if (n.completeNutritionOnly) where += calculated
    }
}
