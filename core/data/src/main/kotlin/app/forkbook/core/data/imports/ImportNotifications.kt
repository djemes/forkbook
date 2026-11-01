package app.forkbook.core.data.imports

import android.content.Context
import app.forkbook.core.data.R
import app.forkbook.core.data.notify.Channel
import app.forkbook.core.data.notify.Notifier
import app.forkbook.core.data.notify.OpenExtra
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.model.ImportJob
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Says an import is done when the user is elsewhere, the point of sharing from another app. Nothing shows while the
 * app is open: the Imports page says it there. Settings › Notifications can turn this off.
 */
@Singleton
class ImportNotifications @Inject constructor(
    @ApplicationContext private val context: Context,
    private val notifier: Notifier,
    private val settings: SettingsRepository,
) {
    /** A tap opens the recipe's review, as Forkcast's opens the estimate. */
    suspend fun ready(job: ImportJob, title: String?) =
        post(job, context.getString(R.string.import_ready), title ?: job.input, OpenExtra.review(job.id))

    suspend fun needsHand(job: ImportJob) =
        post(job, context.getString(R.string.import_needs_hand), job.input, OpenExtra.imports(job.id))

    /** The item was dealt with in the app: what's left would lead nowhere. */
    fun clear(id: String) = notifier.cancel(id)

    private suspend fun post(job: ImportJob, title: String, text: String, open: String) {
        if (notifier.appInForeground() || !settings.settings.first().notifications.importsEnabled) return
        notifier.post(Channel.IMPORTS, job.id, title, text, open)
    }
}
