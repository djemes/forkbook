package app.forkbook.core.data.recipe

import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.db.LibrarySql
import app.forkbook.core.model.LibraryQuery
import app.forkbook.core.model.LibrarySort
import app.forkbook.core.model.RecipeSummary
import app.forkbook.core.model.Tag
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.text.Collator
import javax.inject.Inject
import javax.inject.Singleton

/** The Library's lists: search results, and the cuisines and tags to filter by (LIB-4, LIB-5). */
@Singleton
class LibraryRepository @Inject constructor(db: ForkbookDatabase) {
    private val dao = db.recipeDao()

    fun observeLibrary(query: LibraryQuery): Flow<List<RecipeSummary>> =
        dao.observeSummaries(LibrarySql.build(query).toQuery()).map { rows -> rows.map { it.toModel() }.sortedFor(query) }

    /** One-shot form of [observeLibrary], for tests and checks. */
    suspend fun library(query: LibraryQuery): List<RecipeSummary> =
        dao.summaries(LibrarySql.build(query).toQuery()).map { it.toModel() }.sortedFor(query)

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
