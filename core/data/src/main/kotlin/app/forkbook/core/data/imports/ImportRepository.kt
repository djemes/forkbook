package app.forkbook.core.data.imports

import app.forkbook.core.data.Clock
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.db.ImportJobEntity
import app.forkbook.core.data.image.CoverImageStore
import app.forkbook.core.importer.Duplicates
import app.forkbook.core.importer.ImportPolicy
import app.forkbook.core.importer.TextLinks
import app.forkbook.core.model.ImportJob
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.ImportProblem
import app.forkbook.core.model.ImportStatus
import app.forkbook.core.model.RecipeDraft
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Starts the background work. Apart from the repository so tests need no WorkManager. */
fun interface ImportScheduler {
    suspend fun schedule(delayMs: Long)
}

/** Whether the phone has a connection right now. */
fun interface OnlineCheck {
    fun isOnline(): Boolean
}

/**
 * The Imports queue (IMP-1): every link and text is saved here first, so nothing is lost if the app closes or the
 * phone is offline. [ImportRunner] does the work; this is what the screens and the share target use.
 */
@Singleton
class ImportRepository @Inject constructor(
    db: ForkbookDatabase,
    private val scheduler: ImportScheduler,
    private val online: OnlineCheck,
    private val notifications: ImportNotifications,
    private val clock: Clock,
) {
    private val dao = db.importDao()

    /** What's in the queue, newest first. */
    val jobs: Flow<List<ImportJob>> = dao.observeActive().map { rows -> rows.map { it.toModel() } }

    suspend fun job(id: String): ImportJob? = dao.job(id)?.toModel()

    /** The caption or recipe text a user pasted for a post or a page that needed it (IMP-5). */
    suspend fun provideText(id: String, text: String) {
        val job = dao.job(id) ?: return
        val known = job.toModel().draft ?: RecipeDraft(sourceUrl = job.input.takeIf { job.kind == ImportKind.URL })
        val draft = ImportPipeline.withText(text, known)
        dao.upsert(job.copy(status = ImportStatus.READY_FOR_REVIEW, draftJson = encode(draft), problem = null))
    }

    /** "Use what's there": the post's words go to review as they are (IMP-7, the fallback). */
    suspend fun useWhatsThere(id: String) {
        val job = dao.job(id) ?: return
        dao.upsert(job.copy(status = ImportStatus.READY_FOR_REVIEW, problem = null))
    }

    /** "Find the full recipe" opened: the next link shared in the next half hour belongs to this post (IMP-7). */
    suspend fun findingFullRecipe(id: String) {
        val job = dao.job(id) ?: return
        dao.upsert(job.copy(findingSince = clock.now()))
    }

    suspend fun retry(id: String) {
        val job = dao.job(id) ?: return
        val status = if (online.isOnline()) ImportStatus.QUEUED else ImportStatus.WAITING_NETWORK
        dao.upsert(job.copy(status = status, problem = null, tries = 0, nextTryAt = null))
        scheduler.schedule(0L)
    }

    /** Edits kept for later ("Save as draft", IMP-9): the entry stays in Imports. */
    suspend fun saveDraft(id: String, draft: RecipeDraft) {
        val job = dao.job(id) ?: return
        dao.upsert(job.copy(draftJson = encode(draft), status = ImportStatus.READY_FOR_REVIEW))
    }

    suspend fun markSaved(id: String, recipeId: String) {
        val job = dao.job(id) ?: return
        dao.upsert(job.copy(status = ImportStatus.SAVED, resultRecipeId = recipeId))
        notifications.clear(id)
    }

    /**
     * Whenever the app comes to the front, and after a restart or an app update: anything left unfinished gets its work
     * back, and a retry Doze held back runs now.
     */
    suspend fun recover() {
        val now = clock.now()
        val waiting = dao.unfinished()
        if (waiting.isEmpty()) return
        val next = waiting.minOf { it.nextTryAt ?: now }
        scheduler.schedule((next - now).coerceAtLeast(0L))
    }

}

/** Discard with Undo (Forkcast's rule for anything destructive): two steps, like a recipe's delete, restore and forget. */
@Singleton
class ImportDiscards @Inject constructor(
    db: ForkbookDatabase,
    private val scheduler: ImportScheduler,
    private val covers: CoverImageStore,
    private val notifications: ImportNotifications,
) {
    private val dao = db.importDao()

    /** Off the page with Undo on offer: the draft and its picture stay until [forget]. Returns what [restore] needs. */
    suspend fun discard(id: String): ImportJob? {
        val job = dao.job(id) ?: return null
        dao.upsert(job.copy(status = ImportStatus.DISCARDED, nextTryAt = null))
        notifications.clear(id)
        return job.toModel()
    }

    /** Undo for [discard]: as it was, and back to work if it was waiting. */
    suspend fun restore(job: ImportJob) {
        val row = dao.job(job.id) ?: return
        dao.upsert(row.copy(status = job.status, nextTryAt = job.nextTryAt))
        if (job.status in WAITING) scheduler.schedule(0L)
    }

    /** The Undo went away: nothing of the discarded entry stays. */
    suspend fun forget(id: String) {
        val job = dao.job(id)?.takeIf { it.status == ImportStatus.DISCARDED } ?: return
        job.toModel().draft?.coverPath?.let { covers.delete(it) }
        dao.upsert(job.copy(draftJson = null))
    }

    /** At the start of a process, when no Undo can still be on offer: what one left behind when the app closed. */
    suspend fun forgetDiscarded() = dao.discardedWithDrafts().forEach { forget(it) }

    private companion object {
        val WAITING = setOf(ImportStatus.QUEUED, ImportStatus.WAITING_NETWORK, ImportStatus.FETCHING)
    }
}

/** Everything enters the queue here (IMP-1, IMP-2): saved first, so nothing is lost if the app closes or the phone is offline. */
@Singleton
class ImportIntake @Inject constructor(
    db: ForkbookDatabase,
    private val scheduler: ImportScheduler,
    private val online: OnlineCheck,
    private val clock: Clock,
) {
    private val dao = db.importDao()

    /** What another app shared, or what was pasted: a lone link is a link, and anything else is text. */
    suspend fun add(shared: String): String {
        val text = shared.trim()
        val link = TextLinks.onlyLink(text)
        // A link with a few words around it is still that link; a recipe with a link in it is text.
        return if (link != null && text.length - link.length <= MAX_WORDS_AROUND_LINK) addLink(link) else addText(text)
    }

    private suspend fun addLink(url: String): String {
        val now = clock.now()
        val post = dao.findingSince(now - FINDING_WINDOW_MS)
        post?.let { dao.upsert(it.copy(findingSince = null)) }
        val job = ImportJobEntity(
            id = UUID.randomUUID().toString(),
            createdAt = now,
            kind = ImportKind.URL,
            input = url,
            status = if (online.isOnline()) ImportStatus.QUEUED else ImportStatus.WAITING_NETWORK,
            linkedJobId = post?.id,
        )
        dao.upsert(job)
        scheduler.schedule(0L)
        return job.id
    }

    private suspend fun addText(text: String): String {
        val job = ImportJobEntity(id = UUID.randomUUID().toString(), createdAt = clock.now(), kind = ImportKind.TEXT, input = text, status = ImportStatus.QUEUED)
        val outcome = ImportPipeline.fromText(text) as ImportOutcome.Ready
        dao.upsert(job.copy(status = ImportStatus.READY_FOR_REVIEW, draftJson = encode(outcome.draft)))
        return job.id
    }

    private companion object {
        const val FINDING_WINDOW_MS = 30 * 60_000L
        const val MAX_WORDS_AROUND_LINK = 120
    }
}

/**
 * The background side of the queue, from the worker: takes what's due, one at a time, and says when to run next. Each
 * outcome schedules its own next try, so the screen can say when (Forkcast's `EstimatePolicy`).
 */
@Singleton
class ImportRunner @Inject constructor(
    db: ForkbookDatabase,
    private val pipeline: ImportPipeline,
    private val pictures: DraftPictures,
    private val online: OnlineCheck,
    private val notifications: ImportNotifications,
    private val clock: Clock,
) {
    private val dao = db.importDao()

    /**
     * Runs everything due once, and returns the delay until the next try, or null when nothing is waiting. What's
     * waiting for a connection comes back after [OFFLINE_RECHECK_MS]; the work itself won't start until there is one.
     */
    suspend fun runDue(): Long? {
        dao.unfinished().filter { (it.nextTryAt ?: 0L) <= clock.now() }.forEach { run(it) }
        val left = dao.unfinished()
        if (left.isEmpty()) return null
        val next = left.mapNotNull { it.nextTryAt }.minOrNull() ?: return OFFLINE_RECHECK_MS
        return (next - clock.now()).coerceAtLeast(0L)
    }

    private suspend fun run(row: ImportJobEntity) {
        val fetching = row.copy(status = ImportStatus.FETCHING, nextTryAt = null)
        dao.upsert(fetching)
        val outcome = pipeline.run(fetching.toModel())
        if (discarded(row.id)) return
        when (outcome) {
            is ImportOutcome.Ready -> ready(fetching, outcome.draft)
            is ImportOutcome.NeedsInput -> {
                dao.upsert(fetching.copy(status = ImportStatus.NEEDS_INPUT, problem = outcome.problem, draftJson = outcome.draft?.let(::encode)))
                notifications.needsHand(fetching.toModel())
            }
            is ImportOutcome.Failed -> {
                dao.upsert(fetching.copy(status = ImportStatus.FAILED, problem = outcome.problem))
                notifications.needsHand(fetching.toModel())
            }
            ImportOutcome.TryAgain -> tryAgain(fetching)
        }
    }

    private suspend fun ready(row: ImportJobEntity, found: RecipeDraft) {
        val linked = row.linkedJobId?.let { dao.job(it) }
        val draft = found.copy(
            coverPath = found.imageUrl?.let { pictures.save(it) },
            foundFrom = found.foundFrom ?: linked?.input,
        )
        if (discarded(row.id)) {
            draft.coverPath?.let { pictures.delete(it) }
            return
        }
        dao.upsert(row.copy(status = ImportStatus.READY_FOR_REVIEW, draftJson = encode(draft), problem = null))
        // The post led here: it has done its job, and this entry carries its link.
        linked?.let { dao.upsert(it.copy(status = ImportStatus.DISCARDED)) }
        notifications.ready(row.toModel(), draft.title)
    }

    /** Discard can land during a fetch. What the fetch brought back must not undo it. */
    private suspend fun discarded(id: String) = dao.job(id)?.status != ImportStatus.FETCHING

    private suspend fun tryAgain(row: ImportJobEntity) {
        val now = clock.now()
        when {
            !online.isOnline() -> dao.upsert(row.copy(status = ImportStatus.WAITING_NETWORK))
            row.tries + 1 >= ImportPolicy.MAX_TRIES -> {
                dao.upsert(row.copy(status = ImportStatus.FAILED, problem = ImportProblem.UNREACHABLE, tries = row.tries + 1))
                notifications.needsHand(row.toModel())
            }
            else -> dao.upsert(row.copy(status = ImportStatus.QUEUED, tries = row.tries + 1, nextTryAt = now + ImportPolicy.backoffMs(row.tries + 1)))
        }
    }

    private companion object {
        const val OFFLINE_RECHECK_MS = 30_000L
    }
}

private val DraftJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = false
}

internal fun encode(draft: RecipeDraft): String = DraftJson.encodeToString(RecipeDraft.serializer(), draft)

internal fun ImportJobEntity.toModel() = ImportJob(
    id = id,
    createdAt = createdAt,
    kind = kind,
    input = input,
    platform = platform,
    status = status,
    draft = draftJson?.let { runCatching { DraftJson.decodeFromString(RecipeDraft.serializer(), it) }.getOrNull() },
    problem = problem,
    tries = tries,
    nextTryAt = nextTryAt,
    linkedJobId = linkedJobId,
    resultRecipeId = resultRecipeId,
)

/** Is this draft already in the library (IMP-10)? */
@Singleton
class DuplicateFinder @Inject constructor(db: ForkbookDatabase) {
    private val dao = db.importDao()

    /** The id of a recipe with the same link, or the same title and mostly the same ingredients. */
    suspend fun find(draft: RecipeDraft): String? {
        val url = draft.sourceUrl
        if (url != null) {
            val key = Duplicates.linkKey(url)
            dao.recipesWithLinks().firstOrNull { Duplicates.linkKey(it.sourceUrl) == key }?.let { return it.id }
        }
        val title = draft.title ?: return null
        val lines = Duplicates.ingredientTexts(draft.ingredients)
        return dao.recipeTitles().firstOrNull { row -> Duplicates.sameRecipe(title, lines, row.title, dao.ingredientLines(row.id)) }?.id
    }
}
