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
    private val scheduler: ImportScheduler,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        runner.runDue()?.let { scheduler.schedule(it) }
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
        val start = System.currentTimeMillis()
        var more = runner.readBooks()
        while (more && System.currentTimeMillis() - start < RUN_MS) more = runner.readBooks()
        if (more) scheduler.scheduleBooks() else scheduler.schedule(0L)
        return Result.success()
    }

    private companion object {
        /** Well inside WorkManager's ten minutes, so the system never stops a run halfway through a page. */
        const val RUN_MS = 5 * 60_000L
    }
}

/**
 * Two queues of work: the imports, needing a connection, and the reading of cookbooks' pages, needing none. Every
 * schedule starts both; the book reader ends at once when there's no book to read.
 */
@Singleton
class WorkManagerImportScheduler @Inject constructor(@ApplicationContext private val context: Context) : ImportScheduler {
    override suspend fun schedule(delayMs: Long) {
        val request = OneTimeWorkRequestBuilder<ImportWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        enqueue(WORK_NAME, request)
        scheduleBooks()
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

/** Keeps a draft's picture in app storage, so review shows it and a page's later change can't lose it. */
@Singleton
class DraftPictures @Inject constructor(private val pages: PageClient, private val covers: CoverImageStore) {
    /** Its stored path. Null when it can't be had: a recipe is fine without one. */
    suspend fun save(url: String): String? {
        val bytes = pages.image(url) ?: return null
        return try {
            covers.importBytes(bytes)
        } catch (_: IOException) {
            null
        }
    }

    suspend fun delete(path: String) = covers.delete(path)
}
