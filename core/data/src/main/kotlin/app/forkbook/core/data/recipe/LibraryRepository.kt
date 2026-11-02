package app.forkbook.core.data.recipe

import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.db.LibrarySql
import app.forkbook.core.domain.SearchQuery
import app.forkbook.core.domain.ask.AskParser
import app.forkbook.core.domain.ask.AskRanking
import app.forkbook.core.domain.ask.AskRequest
import app.forkbook.core.domain.ask.AskResults
import app.forkbook.core.domain.ask.AskTerm
import app.forkbook.core.model.LibraryQuery
import app.forkbook.core.model.LibrarySort
import app.forkbook.core.model.RecipeSummary
import app.forkbook.core.model.Tag
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import java.text.Collator
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** What the Library shows: the recipes, and how they answer the Ask bar when it holds something. */
data class LibraryResults(val recipes: List<RecipeSummary>, val ask: AskResults? = null)

/** The Library's lists: search results, and the cuisines and tags to filter by (LIB-4, LIB-5). */
@Singleton
class LibraryRepository @Inject constructor(db: ForkbookDatabase) {
    private val dao = db.recipeDao()

    fun observeLibrary(query: LibraryQuery): Flow<List<RecipeSummary>> =
        dao.observeSummaries(LibrarySql.build(query).toQuery()).map { rows -> rows.map { it.toModel() }.sortedFor(query) }

    /** One-shot form of [observeLibrary], for tests and checks. */
    suspend fun library(query: LibraryQuery): List<RecipeSummary> =
        dao.summaries(LibrarySql.build(query).toQuery()).map { it.toModel() }.sortedFor(query)

    /**
     * The Library for the Ask bar (DSC-1, DSC-2): the request is read by rules, the filters and time narrow the
     * recipes, and the ranking orders them. No AI and no network, ever (CLAUDE.md rule 3, rule 11).
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeResults(query: LibraryQuery): Flow<LibraryResults> {
        val request = AskParser.parse(query.text)
        if (request.isEmpty) return observeLibrary(query.copy(text = "")).map { LibraryResults(it) }
        val base = query.copy(
            text = "",
            filters = query.filters.copy(maxTotalMin = listOfNotNull(query.filters.maxTotalMin, request.maxMinutes).minOrNull()),
        )
        return dao.observeSummaries(LibrarySql.build(base).toQuery()).mapLatest { rows ->
            val candidates = rows.map { it.toModel() }.sortedFor(query)
            val ranked = rank(request, candidates)
            LibraryResults(ranked.recipes, ranked)
        }
    }

    /** One-shot form of [observeResults], for tests. */
    suspend fun results(query: LibraryQuery): LibraryResults {
        val request = AskParser.parse(query.text)
        if (request.isEmpty) return LibraryResults(library(query.copy(text = "")))
        val base = query.copy(
            text = "",
            filters = query.filters.copy(maxTotalMin = listOfNotNull(query.filters.maxTotalMin, request.maxMinutes).minOrNull()),
        )
        val ranked = rank(request, library(base))
        return LibraryResults(ranked.recipes, ranked)
    }

    private suspend fun rank(request: AskRequest, candidates: List<RecipeSummary>): AskResults {
        val title = request.similarTo
        val similar = title?.let { similarity(it) }
        // "Similar to" a title the Library doesn't have: its words are searched instead.
        val asked = if (title != null && similar == null) request.copy(terms = request.terms + AskParser.wordTerms(title)) else request
        val hits = asked.terms.map { idsFor(it) }
        val excluded = asked.without.flatMapTo(HashSet()) { idsFor(it) }
        val withTargets = asked.targets.kcalMax != null || asked.targets.proteinMinG != null
        val adapted = if (withTargets) dao.summaries(LibrarySql.adapted().toQuery()).map { it.toModel() } else emptyList()
        return AskRanking.rank(asked, candidates, hits, excluded, adapted, similar)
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

    /** Cuisines in use, each once whatever its case, in the user's alphabetical order. */
    fun observeCuisines(): Flow<List<String>> = dao.observeCuisines().map { cuisines ->
        cuisines.distinctBy { it.lowercase() }.sortedWith(Collator.getInstance())
    }

    fun observeTags(): Flow<List<Tag>> = dao.observeUsedTags().map { tags ->
        tags.map { it.toModel() }.sortedWith(compareBy(Collator.getInstance()) { it.name })
    }

    /** SQLite sorts titles by code point; people expect their language's alphabetical order. */
    private fun List<RecipeSummary>.sortedFor(query: LibraryQuery) =
        if (query.sort == LibrarySort.TITLE) sortedWith(compareBy(Collator.getInstance()) { it.title }) else this
}
