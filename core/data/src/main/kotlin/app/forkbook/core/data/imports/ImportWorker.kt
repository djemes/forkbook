package app.forkbook.core.data.imports

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.forkbook.core.data.image.CoverImageStore
import app.forkbook.core.network.PageClient
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Works through the queue when there's a connection (IMP-1). */
@HiltWorker
class ImportWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val runner: ImportRunner,
    private val downloads: PictureDownloads,
    private val videos: VideoSearch,
    private val scheduler: WorkManagerImportScheduler,
) : CoroutineWorker(context, params) {

    // Only itself: waking the book reader from here would wake this worker back (NFR-5).
    override suspend fun doWork(): Result {
        val imports = runner.runDue()
        val pictures = downloads.runDue()
        val found = videos.runDue()
        listOfNotNull(imports, pictures, found).minOrNull()?.let { scheduler.scheduleImports(it) }
        return Result.success()
    }
}

/**
 * Reads cookbooks' pages on the phone (IMP-8), with no connection needed (CLAUDE.md rule 11), a few pages at a time so
 * a long book stays inside a worker's time. Then the queue's own worker takes over for anything an AI is to read.
 */
@HiltWorker
class CookbookWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val runner: ImportRunner,
    private val scheduler: WorkManagerImportScheduler,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val hadBooks = runner.hasBooks()
        val start = System.currentTimeMillis()
        var more = hadBooks && runner.readBooks()
        while (more && System.currentTimeMillis() - start < RUN_MS) more = runner.readBooks()
        when (next(hadBooks, more)) {
            Next.BOOKS -> scheduler.scheduleBooks()
            Next.IMPORTS -> scheduler.scheduleImports(0L)
            Next.NOTHING -> Unit
        }
        return Result.success()
    }

    enum class Next { BOOKS, IMPORTS, NOTHING }

    companion object {
        /** Well inside WorkManager's ten minutes, so the system never stops a run halfway through a page. */
        private const val RUN_MS = 5 * 60_000L

        /**
         * What runs after a pass: more pages, or the queue for what the read books found, or nothing at all when there
         * was no book. Handing over with no book used to wake both workers every few seconds, for good.
         */
        fun next(hadBooks: Boolean, more: Boolean): Next = when {
            more -> Next.BOOKS
            hadBooks -> Next.IMPORTS
            else -> Next.NOTHING
        }
    }
}

/**
 * Two queues of work: the imports, needing a connection, and the reading of cookbooks' pages, needing none. Every
 * schedule starts both; the book reader ends at once when there's no book to read.
 */
@Singleton
class WorkManagerImportScheduler @Inject constructor(@ApplicationContext private val context: Context) : ImportScheduler {
    override suspend fun schedule(delayMs: Long) {
        scheduleImports(delayMs)
        scheduleBooks()
    }

    /** The queue's worker alone. */
    suspend fun scheduleImports(delayMs: Long) {
        val request = OneTimeWorkRequestBuilder<ImportWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        enqueue(WORK_NAME, request)
    }

    suspend fun scheduleBooks() = enqueue(BOOKS_NAME, OneTimeWorkRequestBuilder<CookbookWorker>().build())

    private suspend fun enqueue(name: String, request: OneTimeWorkRequest) {
        val manager = WorkManager.getInstance(context)
        // Behind a worker that's running, so it can't cancel it. Otherwise in place of one still waiting: behind that
        // one, a retry or a return to the app would wait as long as Doze holds it.
        val running = withContext(Dispatchers.IO) { manager.getWorkInfosForUniqueWork(name).get() }.any { it.state == WorkInfo.State.RUNNING }
        manager.enqueueUniqueWork(name, if (running) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.REPLACE, request)
    }

    private companion object {
        const val WORK_NAME = "imports"
        const val BOOKS_NAME = "cookbooks"
    }
}

/** Settings › Imports' "Download recipe pictures" (Phase 8.10): off, no picture is downloaded from a link. */
fun interface PictureDownloadsAllowed {
    suspend fun allowed(): Boolean

    companion object {
        val Always = PictureDownloadsAllowed { true }
    }
}

/**
 * Keeps a draft's picture in app storage, so review shows it and a page's later change can't lose it. Nothing is
 * downloaded while Settings › Imports has it off.
 */
@Singleton
class DraftPictures @Inject constructor(
    private val pages: PageClient,
    private val covers: CoverImageStore,
    private val setting: PictureDownloadsAllowed = PictureDownloadsAllowed.Always,
) {
    suspend fun allowed(): Boolean = setting.allowed()

    /** Its stored path. Null when it can't be had: a recipe is fine without one. */
    suspend fun save(url: String): String? {
        if (!setting.allowed()) return null
        val bytes = pages.image(url) ?: return null
        return try {
            covers.importBytes(bytes)
        } catch (_: IOException) {
            null
        }
    }

    suspend fun delete(path: String) = covers.delete(path)
}
