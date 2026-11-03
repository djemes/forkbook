package app.forkbook.core.data.recipe

import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.db.LibrarySql
import app.forkbook.core.domain.SearchQuery
import app.forkbook.core.domain.ask.AskParser
import app.forkbook.core.domain.ask.AskRanking
import app.forkbook.core.domain.ask.AskRequest
import app.forkbook.core.domain.ask.AskResults
import app.forkbook.core.domain.ask.AskTerm
import app.forkbook.core.model.CuisineGroup
import app.forkbook.core.model.LibraryQuery
import app.forkbook.core.model.LibrarySort
import app.forkbook.core.model.RecipeGroups
import app.forkbook.core.model.RecipeSummary
import app.forkbook.core.model.Tag
import app.forkbook.core.model.TypeGroup
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import java.text.Collator
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What the Library shows: the recipes, how they answer the Ask bar when it holds something, and each recipe's groups
 * (LIB-12) when the query needed them (Group by, a group filter, or a cuisine or type in the Ask bar).
 */
data class LibraryResults(val recipes: List<RecipeSummary>, val ask: AskResults? = null, val groups: Map<String, RecipeGroups> = emptyMap())

/** The cuisines and types the Library's recipes are in, for Filters (LIB-12). */
data class GroupChoices(val cuisines: Set<CuisineGroup> = emptySet(), val types: Set<TypeGroup> = emptySet())

/** The Library's lists: search results, and the groups and tags to filter by (LIB-4, LIB-5, LIB-12). */
@Singleton
@Suppress("TooManyFunctions") // The list, the Ask answer, groups and filter choices: one function per question the Library asks.
class LibraryRepository @Inject constructor(db: ForkbookDatabase, private val recipeGroups: RecipeGroupsRepository) {
    private val dao = db.recipeDao()

    /** The Library with its search text as a plain full-text search, its filters and its sort. */
    fun observeLibrary(query: LibraryQuery): Flow<List<RecipeSummary>> {
        val groups = if (query.usesGroups) recipeGroups.observeGroups() else flowOf(emptyMap())
        return combine(dao.observeSummaries(LibrarySql.build(query).toQuery()), groups) { rows, g -> inGroups(query, rows.map { it.toModel() }, g) }
    }

    /** One-shot form of [observeLibrary], for tests and checks. */
    suspend fun library(query: LibraryQuery): List<RecipeSummary> {
        val groups = if (query.usesGroups) recipeGroups.groups() else emptyMap()
        return inGroups(query, dao.summaries(LibrarySql.build(query).toQuery()).map { it.toModel() }, groups)
    }

    /** The recipes in the user's sort, narrowed by the cuisine and type filters. */
    private fun inGroups(query: LibraryQuery, recipes: List<RecipeSummary>, groups: Map<String, RecipeGroups>): List<RecipeSummary> {
        val f = query.filters
        return recipes.sortedFor(query).filter { recipe ->
            val g = groups[recipe.id] ?: RecipeGroups()
            (f.cuisine == null || g.cuisine == f.cuisine) && (f.type == null || g.type == f.type)
        }
    }

    /**
     * The Library, and its answer to the Ask bar (DSC-1, DSC-2): the request is read by rules, the filters and time
     * narrow the recipes, and the ranking orders them. No AI and no network, ever (CLAUDE.md rule 3, rule 11).
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeResults(query: LibraryQuery): Flow<LibraryResults> {
        val request = AskParser.parse(query.text, query.words)
        val groups = if (query.usesGroups || request.usesGroups) recipeGroups.observeGroups() else flowOf(emptyMap())
        val rows = dao.observeSummaries(LibrarySql.build(base(query, request)).toQuery())
        return combine(rows, groups) { r, g -> r to g }.mapLatest { (r, g) -> answer(query, request, r.map { it.toModel() }, g) }
    }

    /** One-shot form of [observeResults], for tests. */
    suspend fun results(query: LibraryQuery): LibraryResults {
        val request = AskParser.parse(query.text, query.words)
        val groups = if (query.usesGroups || request.usesGroups) recipeGroups.groups() else emptyMap()
        return answer(query, request, dao.summaries(LibrarySql.build(base(query, request)).toQuery()).map { it.toModel() }, groups)
    }

    /** The SQL part of a query: no text (the Ask bar ranks in Kotlin), and the request's time limit as a filter. */
    private fun base(query: LibraryQuery, request: AskRequest) = query.copy(
        text = "",
        filters = query.filters.copy(maxTotalMin = listOfNotNull(query.filters.maxTotalMin, request.maxMinutes).minOrNull()),
    )

    private suspend fun answer(query: LibraryQuery, request: AskRequest, rows: List<RecipeSummary>, groups: Map<String, RecipeGroups>): LibraryResults {
        val candidates = inGroups(query, rows, groups)
        if (request.isEmpty) return LibraryResults(candidates, groups = groups)
        val ranked = rank(request, candidates, groups)
        return LibraryResults(ranked.recipes, ranked, groups)
    }

    /** The groups the Library's recipes are in, for Filters. */
    fun observeGroupChoices(): Flow<GroupChoices> = recipeGroups.observeGroups().map { groups ->
        GroupChoices(groups.values.mapTo(HashSet()) { it.cuisine }, groups.values.mapTo(HashSet()) { it.type })
    }

    private suspend fun rank(request: AskRequest, candidates: List<RecipeSummary>, groups: Map<String, RecipeGroups>): AskResults {
        val title = request.similarTo
        val similar = title?.let { similarity(it) }
        // "Similar to" a title the Library doesn't have: its words are searched instead.
        val asked = if (title != null && similar == null) request.copy(terms = request.terms + AskParser.wordTerms(title)) else request
        val hits = asked.terms.map { idsFor(it) + inGroups(it, groups) }
        val excluded = asked.without.flatMapTo(HashSet()) { idsFor(it) }
        val adapted = if (!asked.targets.isEmpty) dao.summaries(LibrarySql.adapted().toQuery()).map { it.toModel() } else emptyList()
        return AskRanking.rank(asked, candidates, hits, excluded, adapted, similar)
    }

    /** Recipes a cuisine or type word finds through their groups (LIB-12): a lasagna is Italian without saying so. */
    private fun inGroups(term: AskTerm, groups: Map<String, RecipeGroups>): Set<String> {
        if (!term.usesGroups) return emptySet()
        return groups.filterValues { it.cuisine in term.cuisines || it.type == term.type }.keys
    }

    private suspend fun idsFor(term: AskTerm): Set<String> =
        SearchQuery.anyOf(term.words)?.let { dao.ids(LibrarySql.ftsIds(it).toQuery()).toSet() } ?: emptySet()

    /** How alike each recipe is to the one titled [title], or null when no recipe has that title. */
    private suspend fun similarity(title: String): Map<String, Double>? {
        val words = AskParser.wordTerms(title).flatMap { it.words }
        val match = SearchQuery.inTitle(words.joinToString(" ")) ?: return null
        val sources = dao.ids(LibrarySql.ftsIds(match).toQuery())
        if (sources.isEmpty()) return null
        val all = dao.summaries(LibrarySql.build(LibraryQuery()).toQuery()).associateBy { it.id }
        // The closest title: the shortest one holding every word ("Lasagna" before "Lasagna soup").
        val source = sources.mapNotNull { all[it] }.minByOrNull { it.title.length } ?: return null
        val names = dao.ingredientNames().groupBy({ it.recipeId }, { it.name })
        val mine = AskRanking.ingredientWords(names[source.id].orEmpty())
        val cuisine = source.cuisine?.lowercase(Locale.ROOT)
        return names.keys.filter { it != source.id }.mapNotNull { id ->
            val other = all[id] ?: return@mapNotNull null
            val score = AskRanking.similarity(mine, AskRanking.ingredientWords(names[id].orEmpty()), cuisine != null && other.cuisine?.lowercase(Locale.ROOT) == cuisine)
            if (score >= AskRanking.SIMILAR_ENOUGH) id to score else null
        }.toMap()
    }

    fun observeTags(): Flow<List<Tag>> = dao.observeUsedTags().map { tags ->
        tags.map { it.toModel() }.sortedWith(compareBy(Collator.getInstance()) { it.name })
    }

    /** SQLite sorts titles by code point; people expect their language's alphabetical order. */
    private fun List<RecipeSummary>.sortedFor(query: LibraryQuery) =
        if (query.sort == LibrarySort.TITLE) sortedWith(compareBy(Collator.getInstance()) { it.title }) else this
}
