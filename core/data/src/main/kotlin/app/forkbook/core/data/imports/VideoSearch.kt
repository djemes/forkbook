package app.forkbook.core.data.imports

import app.forkbook.core.data.Clock
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.db.ImportJobEntity
import app.forkbook.core.data.db.RecipeSourceRow
import app.forkbook.core.data.recipe.RecipeRepository
import app.forkbook.core.importer.ImportPolicy
import app.forkbook.core.importer.RecipePage
import app.forkbook.core.model.ImportJob
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.ImportStatus
import app.forkbook.core.model.SourcePlatform
import app.forkbook.core.model.VideoFind
import app.forkbook.core.model.VideoFindState
import app.forkbook.core.network.Fetched
import app.forkbook.core.network.PageClient
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** What "Find videos for my recipes" would look at: [pages] to read again, and [posts] that are videos themselves. */
data class VideoSearchPlan(val pages: List<RecipeSourceRow>, val posts: List<Pair<String, String>>) {
    val total: Int get() = pages.size + posts.size
}

/**
 * "Find videos for my recipes" (Phase 8.15), started only by the user, after they see how many recipes it looks at. A
 * recipe from a YouTube video, a TikTok or a reel gets that post at once; for the rest, their source pages are read
 * again in the background by one Imports entry ([ImportKind.VIDEOS]) with the same rules as an import, no AI. A video
 * lands only on a recipe that still has none. The entry waits for a connection, counts up, and goes when it's done;
 * Settings › Imports says how it went.
 */
@Singleton
class VideoSearch @Inject constructor(
    db: ForkbookDatabase,
    private val recipes: RecipeRepository,
    private val pages: PageClient,
    private val scheduler: ImportScheduler,
    private val online: OnlineCheck,
    private val clock: Clock,
) {
    private val dao = db.importDao()

    /** The last search, running or finished, for Settings › Imports. */
    val latest: Flow<ImportJob?> = dao.observeLatest(ImportKind.VIDEOS).map { it?.toModel() }

    suspend fun plan(): VideoSearchPlan {
        val (posts, rest) = recipes.withoutVideo().partition { it.sourcePlatform in POSTS }
        return VideoSearchPlan(
            pages = rest.filter { it.sourcePlatform == SourcePlatform.WEB || it.sourcePlatform == null },
            posts = posts.mapNotNull { row -> ImportPipeline.postVideo(row.sourceUrl)?.let { row.id to it } },
        )
    }

    /** Starts it: the posts at once, the pages by an entry. Returns the entry's id, or null when no page is left to read. */
    suspend fun start(plan: VideoSearchPlan): String? {
        plan.posts.forEach { (id, video) -> recipes.setVideoIfNone(id, video) }
        if (plan.pages.isEmpty()) return null
        dao.unfinished().firstOrNull { it.kind == ImportKind.VIDEOS }?.let { return it.id }
        val now = clock.now()
        val job = ImportJobEntity(
            id = UUID.randomUUID().toString(),
            createdAt = now,
            kind = ImportKind.VIDEOS,
            input = encodeVideos(plan.pages.map { VideoFind(it.id, it.title, it.sourceUrl) }),
            status = if (online.isOnline()) ImportStatus.QUEUED else ImportStatus.WAITING_NETWORK,
            runStartedAt = now,
        )
        dao.upsert(job)
        scheduler.schedule(0L)
        return job.id
    }

    /** Every search waiting, from the queue's worker. Returns when to come back, or null when none is left. */
    suspend fun runDue(): Long? {
        waiting().forEach { run(it) }
        val left = waiting()
        return when {
            left.isEmpty() -> null
            left.any { it.status == ImportStatus.QUEUED } -> 0L
            else -> OFFLINE_RECHECK_MS
        }
    }

    private suspend fun waiting() = dao.unfinished().filter { it.kind == ImportKind.VIDEOS }

    private suspend fun run(row: ImportJobEntity) {
        val list = decodeVideos(row.input)
        when {
            ImportPolicy.pastHardCap(row.runStartedAt ?: row.createdAt, clock.now()) ->
                finish(row.id, list.map { if (it.state == VideoFindState.WAITING) it.copy(state = VideoFindState.FAILED) else it })
            !online.isOnline() -> dao.upsert(row.copy(status = ImportStatus.WAITING_NETWORK))
            else -> search(row, list)
        }
    }

    /** A few pages at a time, each answer written down as it comes, so the card counts up and a stopped run goes on. */
    private suspend fun search(row: ImportJobEntity, start: List<VideoFind>) {
        dao.upsert(row.copy(status = ImportStatus.FETCHING))
        var list = start
        val lock = Mutex()
        val gate = Semaphore(PARALLEL)
        coroutineScope {
            start.withIndex().filter { it.value.state == VideoFindState.WAITING }.take(PER_RUN).map { (i, find) ->
                async {
                    gate.withPermit {
                        if (gone(row.id)) return@withPermit
                        val state = look(find)
                        lock.withLock {
                            list = list.toMutableList().also { it[i] = find.copy(state = state) }
                            dao.job(row.id)?.takeIf { it.status == ImportStatus.FETCHING }?.let { dao.upsert(it.copy(input = encodeVideos(list))) }
                        }
                    }
                }
            }.awaitAll()
        }
        if (!gone(row.id)) finish(row.id, list)
    }

    private suspend fun look(find: VideoFind): VideoFindState = when (val fetched = pages.page(find.url)) {
        is Fetched.Ok -> {
            val video = RecipePage.read(fetched.value.html, fetched.value.url).video
            if (video != null && recipes.setVideoIfNone(find.recipeId, video)) VideoFindState.FOUND else VideoFindState.NONE
        }
        Fetched.Unreachable -> if (online.isOnline()) VideoFindState.FAILED else VideoFindState.WAITING
        else -> VideoFindState.FAILED
    }

    /** All looked at: the entry goes, and Settings says how it went. Some left: it waits for a connection, or runs again. */
    private suspend fun finish(id: String, list: List<VideoFind>) {
        val row = dao.job(id) ?: return
        val status = when {
            list.any { it.state == VideoFindState.WAITING } -> if (online.isOnline()) ImportStatus.QUEUED else ImportStatus.WAITING_NETWORK
            else -> ImportStatus.SAVED
        }
        dao.upsert(row.copy(status = status, input = encodeVideos(list)))
    }

    /** Discarded: the search stops where it is. */
    private suspend fun gone(id: String) = dao.job(id)?.status.let { it == null || it == ImportStatus.DISCARDED }

    private companion object {
        val POSTS = setOf(SourcePlatform.YOUTUBE, SourcePlatform.TIKTOK, SourcePlatform.INSTAGRAM)
        const val PARALLEL = 3

        /** A run's share, well inside a worker's ten minutes; the rest go in the next run. */
        const val PER_RUN = 40
        const val OFFLINE_RECHECK_MS = 30_000L
    }
}

private val VideosSerializer = ListSerializer(VideoFind.serializer())
private val VideosJson = Json { ignoreUnknownKeys = true }

/** A video search's list, kept as JSON in its row's `input` (no schema change). */
internal fun encodeVideos(videos: List<VideoFind>): String = VideosJson.encodeToString(VideosSerializer, videos)

internal fun decodeVideos(json: String): List<VideoFind> = runCatching { VideosJson.decodeFromString(VideosSerializer, json) }.getOrDefault(emptyList())

/** Retry now: the pages that couldn't be opened are read again. */
internal fun retriedVideos(json: String): String =
    encodeVideos(decodeVideos(json).map { if (it.state == VideoFindState.FAILED) it.copy(state = VideoFindState.WAITING) else it })
