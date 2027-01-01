package app.forkbook.core.data.notify

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.domain.plan.ReminderRules
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Runs the reminders that are due, then plans its own next run: Forkcast's reminder chain. Inexact on purpose, a few
 * minutes either way, so it needs no alarm permission.
 */
@HiltWorker
class ReminderWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val reminders: PlanReminders,
    private val scheduler: ReminderScheduler,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { reminders.run() }.onFailure { if (it is CancellationException) throw it }
        // Planned even when this run failed, and always a success: what follows a failed job never runs.
        scheduler.schedule(ExistingWorkPolicy.APPEND_OR_REPLACE)
        return Result.success()
    }
}

/** Plans the single reminder job from the settings. */
@Singleton
class ReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val reminders: PlanReminders,
) {
    /**
     * Keeps the job in step with the settings. The first pass keeps an existing job, where Forkcast replaces it: the app
     * is often started by the job itself, which replacing would cancel before it could remind.
     */
    fun start(scope: CoroutineScope) {
        scope.launch {
            var policy = ExistingWorkPolicy.KEEP
            settings.settings.map { s -> s.notifications.let { listOf(it.prepEnabled, it.prepMinute, it.freezerEnabled, it.freezerMinute) } }
                .distinctUntilChanged()
                .collect {
                    schedule(policy)
                    policy = ExistingWorkPolicy.REPLACE
                }
        }
    }

    internal suspend fun schedule(policy: ExistingWorkPolicy) {
        val work = WorkManager.getInstance(context)
        val minutes = ReminderRules.minutesUntilNext(reminders.now(), reminders.minutes())
        if (minutes == null) {
            // Not from inside the job: it ends by itself.
            if (policy != ExistingWorkPolicy.APPEND_OR_REPLACE) work.cancelUniqueWork(NAME)
            return
        }
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            // A minute late rather than early, so the time has come when it runs.
            .setInitialDelay(minutes + 1L, TimeUnit.MINUTES)
            .build()
        work.enqueueUniqueWork(NAME, policy, request)
    }

    companion object {
        const val NAME = "reminders"
    }
}
