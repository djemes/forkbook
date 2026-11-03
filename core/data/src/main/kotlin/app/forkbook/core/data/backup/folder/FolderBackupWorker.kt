package app.forkbook.core.data.backup.folder

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.forkbook.core.data.Clock
import app.forkbook.core.data.R
import app.forkbook.core.data.notify.Channel
import app.forkbook.core.data.notify.Notifier
import app.forkbook.core.data.notify.OpenExtra
import app.forkbook.core.data.secrets.SecretName
import app.forkbook.core.data.secrets.SecretStore
import app.forkbook.core.data.settings.DevicePrefs
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.domain.BackupRetention
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** "Now" where the phone is, for the schedule. */
private fun Clock.zoned(): ZonedDateTime = Instant.ofEpochMilli(now()).atZone(ZoneId.systemDefault())

/**
 * The automatic backup to the chosen folder, Forkcast's `FolderBackupWorker`: a daily job around the chosen time that
 * backs up only on the chosen days.
 */
@HiltWorker
class FolderBackupWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val backups: FolderBackupRepository,
    private val device: DevicePrefs,
    private val problems: FolderProblemNotifier,
    private val settings: SettingsRepository,
    private val clock: Clock,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val s = settings.settings.first().backup
        if (!BackupRetention.isChosenDay(clock.zoned(), s.days, s.minute)) return Result.success()
        val problem = backups.backupNow() ?: return Result.success().also { problems.clear() }
        return when (problem) {
            FolderProblem.NO_FOLDER -> Result.success()
            // Needs the user: say so now.
            FolderProblem.FOLDER_LOST, FolderProblem.PASSWORD_MISSING -> {
                problems.notify(problem)
                Result.success()
            }
            // Passing trouble: try again later (backoff from 30 min); the second failure in a row notifies.
            FolderProblem.WRITE_FAILED -> {
                if (device.state.value.backupFailures >= NOTIFY_AFTER) problems.notify(problem)
                if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.success()
            }
        }
    }

    companion object {
        const val MAX_RETRIES = 3
        const val NOTIFY_AFTER = 2
    }
}

/** Plans the backup work from the settings and whether a folder is chosen on this phone. */
@Singleton
class FolderBackupScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val device: DevicePrefs,
    private val secrets: SecretStore,
    private val clock: Clock,
) {
    /** Keeps the schedule in step with the settings (the first pass keeps an existing schedule). */
    fun start(scope: CoroutineScope) {
        // "Time for a backup" counts from the first run on this phone.
        if (device.state.value.firstSeenAt == null) device.update { it.copy(firstSeenAt = clock.now()) }
        scope.launch {
            var first = true
            combine(settings.settings, device.state, secrets.present) { s, d, present ->
                Plan(s.backup.auto && d.backupFolder != null && SecretName.BACKUP_PASSWORD in present, s.backup.days, s.backup.minute)
            }
                .distinctUntilChanged()
                .collect { plan ->
                    schedule(plan, replace = !first)
                    first = false
                }
        }
    }

    /** What the schedule depends on (retention is read at run time); [on] needs a folder and the backup password. */
    private data class Plan(val on: Boolean, val days: Set<Int>, val minute: Int)

    private fun schedule(plan: Plan, replace: Boolean) {
        val wm = WorkManager.getInstance(context)
        val delay = BackupRetention.delayUntilNext(clock.zoned(), plan.days, plan.minute)
        if (!plan.on || delay == null) {
            wm.cancelUniqueWork(NAME)
            return
        }
        // First run at the next chosen day and time, then daily around that time; off days do nothing.
        val request = PeriodicWorkRequestBuilder<FolderBackupWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(delay.toMinutes(), TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiresStorageNotLow(true).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_MINUTES, TimeUnit.MINUTES)
            .build()
        val policy = if (replace) ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE else ExistingPeriodicWorkPolicy.KEEP
        wm.enqueueUniquePeriodicWork(NAME, policy, request)
    }

    companion object {
        const val NAME = "folder_backup"
        private const val BACKOFF_MINUTES = 30L
    }
}

/** "Backup problems" notifications on their silent channel; a tap opens Backup & data. */
@Singleton
class FolderProblemNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
    private val notifier: Notifier,
    private val settings: SettingsRepository,
) {
    suspend fun notify(problem: FolderProblem) {
        if (!settings.settings.first().notifications.backupFailedEnabled) return
        val text = context.getString(
            when (problem) {
                FolderProblem.FOLDER_LOST, FolderProblem.NO_FOLDER -> R.string.notif_backup_folder_lost
                FolderProblem.PASSWORD_MISSING -> R.string.notif_backup_password_missing
                FolderProblem.WRITE_FAILED -> R.string.notif_backup_write_failed
            },
        )
        notifier.post(Channel.BACKUP_FAILED, TAG, context.getString(R.string.notif_backup_title), text, OpenExtra.BACKUP)
    }

    /** A backup worked: an old problem notification is out of date. */
    fun clear() = notifier.cancel(TAG)

    companion object {
        const val TAG = "backup_problem"
    }
}
