package app.forkbook.core.data.imports

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.forkbook.core.data.R
import app.forkbook.core.data.image.CoverImageStore
import app.forkbook.core.data.notify.Channel
import app.forkbook.core.data.notify.OpenExtra
import app.forkbook.core.model.ImportJob
import app.forkbook.core.network.PageClient
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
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
        runner.runDue()?.let(scheduler::schedule)
        return Result.success()
    }
}

/** One queue at a time, needing a connection. New work waits behind what's running, so it can't cancel it. */
@Singleton
class WorkManagerImportScheduler @Inject constructor(@ApplicationContext private val context: Context) : ImportScheduler {
    override fun schedule(delayMs: Long) {
        val request = OneTimeWorkRequestBuilder<ImportWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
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
}

/**
 * Says an import is done when the user is elsewhere, the point of sharing from another app. Nothing shows while the
 * app is open: the Imports page says it there.
 */
@Singleton
class ImportNotifications @Inject constructor(@ApplicationContext private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    fun ready(job: ImportJob, title: String?) = post(job, context.getString(R.string.import_ready), title ?: job.input)

    fun needsHand(job: ImportJob) = post(job, context.getString(R.string.import_needs_hand), job.input)

    // The check is right before the post; lint can't follow it through the helper.
    @SuppressLint("MissingPermission")
    private fun post(job: ImportJob, title: String, text: String) {
        if (!canPost() || appInForeground()) return
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(OpenExtra.NAME, OpenExtra.imports(job.id))
        }
        val open = intent?.let { PendingIntent.getActivity(context, job.id.hashCode(), it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE) }
        val notification = NotificationCompat.Builder(context, Channel.IMPORTS.id)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            manager.notify(job.id, ID, notification)
        } catch (_: SecurityException) {
            // Permission revoked between the check and the post.
        }
    }

    private fun canPost(): Boolean =
        manager.areNotificationsEnabled() && (
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            )

    private fun appInForeground(): Boolean {
        val info = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(info)
        return info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }

    private companion object {
        const val ID = 2
    }
}
