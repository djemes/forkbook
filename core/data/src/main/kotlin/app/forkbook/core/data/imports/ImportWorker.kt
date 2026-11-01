package app.forkbook.core.data.imports

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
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

/** One queue at a time, needing a connection. */
@Singleton
class WorkManagerImportScheduler @Inject constructor(@ApplicationContext private val context: Context) : ImportScheduler {
    override suspend fun schedule(delayMs: Long) {
        val request = OneTimeWorkRequestBuilder<ImportWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        val manager = WorkManager.getInstance(context)
        // Behind a worker that's running, so it can't cancel it. Otherwise in place of one still waiting: behind that
        // one, a retry or a return to the app would wait as long as Doze holds it.
        val running = withContext(Dispatchers.IO) { manager.getWorkInfosForUniqueWork(WORK_NAME).get() }.any { it.state == WorkInfo.State.RUNNING }
        manager.enqueueUniqueWork(WORK_NAME, if (running) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.REPLACE, request)
    }

    private companion object {
        const val WORK_NAME = "imports"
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
