package app.forkbook.core.data.imports

import android.net.Uri
import app.forkbook.core.data.Clock
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.db.ImportJobEntity
import app.forkbook.core.data.image.CoverImageStore
import app.forkbook.core.data.recipe.RecipeRepository
import app.forkbook.core.importer.ImportPolicy
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.ImportProblem
import app.forkbook.core.model.ImportStatus
import app.forkbook.core.model.PictureFetch
import app.forkbook.core.model.PictureState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The pictures of recipes just added from a file, downloaded from their links in the background (Phase 8.10), so Add
 * never waits on them and an offline phone gets them later. One Imports entry ([ImportKind.PICTURES]) per Add counts
 * them up; it goes when they're all in, and stays to say how many couldn't be downloaded, with Retry and Add photo for
 * each. A picture lands only on a recipe that still has none: one the user added meanwhile stays.
 *
 * Nothing is downloaded while Settings › Imports has it off ([DraftPictures.allowed]).
 */
@Singleton
@Suppress("LongParameterList", "TooManyFunctions") // Where a picture comes from and the places it can go; a function per step.
class PictureDownloads @Inject constructor(
    db: ForkbookDatabase,
    private val pictures: DraftPictures,
    private val covers: CoverImageStore,
    private val recipes: RecipeRepository,
    private val scheduler: ImportScheduler,
    private val online: OnlineCheck,
    private val clock: Clock,
) {
    private val dao = db.importDao()

    /** An entry for [fetches], started at once; null when there's nothing to download or downloading is off. */
    suspend fun queue(fetches: List<PictureFetch>): String? {
        if (fetches.isEmpty() || !pictures.allowed()) return null
        val now = clock.now()
        val job = ImportJobEntity(
            id = UUID.randomUUID().toString(),
            createdAt = now,
            kind = ImportKind.PICTURES,
            input = encodePictures(fetches),
            status = if (online.isOnline()) ImportStatus.QUEUED else ImportStatus.WAITING_NETWORK,
            runStartedAt = now,
        )
        dao.upsert(job)
        scheduler.schedule(0L)
        return job.id
    }

    /** Every pictures entry waiting, from the queue's worker. Returns when to come back, or null when none is left. */
    suspend fun runDue(): Long? {
        waiting().forEach { run(it) }
        val left = waiting()
        return when {
            left.isEmpty() -> null
            left.any { it.status == ImportStatus.QUEUED } -> 0L
            else -> OFFLINE_RECHECK_MS
        }
    }

    private suspend fun waiting() = dao.unfinished().filter { it.kind == ImportKind.PICTURES }

    private suspend fun run(row: ImportJobEntity) {
        val list = decodePictures(row.input)
        when {
            !pictures.allowed() -> dao.upsert(row.copy(status = ImportStatus.DISCARDED))
            ImportPolicy.pastHardCap(row.runStartedAt ?: row.createdAt, clock.now()) ->
                finish(row.id, list.map { if (it.state == PictureState.WAITING) it.copy(state = PictureState.FAILED) else it })
            !online.isOnline() -> dao.upsert(row.copy(status = ImportStatus.WAITING_NETWORK))
            else -> download(row, list)
        }
    }

    /** A few at a time, each one written down as it lands, so the card counts up and a stopped run starts where it was. */
    private suspend fun download(row: ImportJobEntity, start: List<PictureFetch>) {
        dao.upsert(row.copy(status = ImportStatus.FETCHING))
        var list = start
        val lock = Mutex()
        val gate = Semaphore(PARALLEL)
        coroutineScope {
            start.withIndex().filter { it.value.state == PictureState.WAITING }.take(PER_RUN).map { (i, fetch) ->
                async {
                    gate.withPermit {
                        if (gone(row.id)) return@withPermit
                        val state = fetch(fetch)
                        lock.withLock {
                            list = list.toMutableList().also { it[i] = fetch.copy(state = state) }
                            dao.job(row.id)?.takeIf { it.status == ImportStatus.FETCHING }?.let { dao.upsert(it.copy(input = encodePictures(list))) }
                        }
                    }
                }
            }.awaitAll()
        }
        if (!gone(row.id)) finish(row.id, list)
    }

    /** Done, failed, or still waiting when the connection went mid-run. */
    private suspend fun fetch(fetch: PictureFetch): PictureState {
        if (!wantsPicture(fetch)) return PictureState.DONE
        val path = pictures.save(fetch.url) ?: return if (online.isOnline()) PictureState.FAILED else PictureState.WAITING
        if (!place(fetch, path)) pictures.delete(path)
        return PictureState.DONE
    }

    /** All in: the entry goes. Some failed: it says so. Some left: it waits for a connection, or runs again. */
    private suspend fun finish(id: String, list: List<PictureFetch>) {
        val row = dao.job(id) ?: return
        val status = when {
            list.any { it.state == PictureState.WAITING } -> if (online.isOnline()) ImportStatus.QUEUED else ImportStatus.WAITING_NETWORK
            list.any { it.state == PictureState.FAILED } -> ImportStatus.NEEDS_INPUT
            else -> ImportStatus.SAVED
        }
        dao.upsert(row.copy(status = status, input = encodePictures(list), problem = ImportProblem.PICTURES_FAILED.takeIf { status == ImportStatus.NEEDS_INPUT }))
    }

    /**
     * "Add photo" on the card, for picture [index] of entry [id]: the photo the user picked, saved like any cover. False
     * when it can't be read.
     */
    suspend fun addPhoto(id: String, index: Int, uri: Uri): Boolean {
        val path = try {
            covers.import(uri)
        } catch (e: CancellationException) {
            throw e
        } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
            // ImageDecoder throws several kinds for a picture it can't read.
            return false
        }
        usePicture(id, index, path)
        return true
    }

    /** A picture already in app storage, at [path], for picture [index] of entry [id]: Add photo's second half. */
    internal suspend fun usePicture(id: String, index: Int, path: String) {
        val list = dao.job(id)?.let { decodePictures(it.input) }
        val fetch = list?.getOrNull(index)
        if (fetch == null || !place(fetch, path)) covers.delete(path)
        if (list != null && fetch != null) finish(id, list.toMutableList().also { it[index] = fetch.copy(state = PictureState.DONE) })
    }

    /** Whether the recipe or the import a picture is for is still there and still has no picture. */
    private suspend fun wantsPicture(fetch: PictureFetch): Boolean {
        fetch.recipeId?.let { return recipes.get(it)?.coverImagePath == null }
        val job = fetch.importId?.let { dao.job(it) } ?: return false
        return when (job.status) {
            ImportStatus.SAVED -> job.resultRecipeId?.let { recipes.get(it)?.coverImagePath == null } == true
            ImportStatus.DISCARDED -> false
            else -> job.toModel().draft?.coverPath == null
        }
    }

    /**
     * [path] as the picture of the recipe it's for, or of the import waiting for review, or of the recipe that import
     * was saved as. False when neither wants it any more.
     */
    private suspend fun place(fetch: PictureFetch, path: String): Boolean {
        val recipeId = fetch.recipeId
        val job = if (recipeId == null) fetch.importId?.let { dao.job(it) } else null
        val draft = job?.toModel()?.draft
        return when {
            recipeId != null -> recipes.setCoverIfNone(recipeId, path)
            job == null || job.status == ImportStatus.DISCARDED -> false
            job.status == ImportStatus.SAVED -> job.resultRecipeId?.let { recipes.setCoverIfNone(it, path) } == true
            draft == null || draft.coverPath != null -> false
            else -> {
                dao.upsert(job.copy(draftJson = encode(draft.copy(coverPath = path, pictureFailed = false))))
                true
            }
        }
    }

    /** Discarded, or Undo took the recipes out again. */
    private suspend fun gone(id: String) = dao.job(id)?.status.let { it == null || it == ImportStatus.DISCARDED }

    private companion object {
        const val PARALLEL = 4

        /** A run's share, well inside a worker's ten minutes; the rest go in the next run. */
        const val PER_RUN = 60
        const val OFFLINE_RECHECK_MS = 30_000L
    }
}

private val PicturesSerializer = ListSerializer(PictureFetch.serializer())
private val PicturesJson = Json { ignoreUnknownKeys = true }

/** A pictures entry's list, kept as JSON in its row's `input` (no schema change). */
internal fun encodePictures(pictures: List<PictureFetch>): String = PicturesJson.encodeToString(PicturesSerializer, pictures)

internal fun decodePictures(json: String): List<PictureFetch> = runCatching { PicturesJson.decodeFromString(PicturesSerializer, json) }.getOrDefault(emptyList())

/** Retry now: the pictures that failed wait to be downloaded again. */
internal fun retriedPictures(json: String): String =
    encodePictures(decodePictures(json).map { if (it.state == PictureState.FAILED) it.copy(state = PictureState.WAITING) else it })
