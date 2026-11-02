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

    /** A cookbook's recipes are found: the checklist is in Imports. */
    suspend fun candidates(job: ImportJob) {
        val n = job.candidates.size
        val res = context.resources
        val text = job.bookTitle?.let { res.getQuantityString(R.plurals.book_found_in, n, n, it) } ?: res.getQuantityString(R.plurals.book_found, n, n)
        post(job, context.getString(R.string.book_found_title), text, OpenExtra.imports(job.id))
    }

    /** The last of a cookbook's recipes is read: one notification for them all, under the cookbook's id. */
    suspend fun bookDone(book: ImportJob, ready: Int, needHand: Int) {
        val res = context.resources
        val text = listOfNotNull(
            res.getQuantityString(R.plurals.book_done_ready, ready, ready).takeIf { ready > 0 },
            res.getQuantityString(R.plurals.book_done_hand, needHand, needHand).takeIf { needHand > 0 },
        ).joinToString(" ")
        if (text.isEmpty()) return
        post(book, book.bookTitle ?: context.getString(R.string.book_untitled), text, OpenExtra.imports(book.id))
    }

    /**
     * Every AI service was turned away or has a rejected key: the fix is in Settings › AI services, so the tap opens it,
     * as Forkcast's key-problem notification does.
     */
    suspend fun keyProblem() {
        if (notifier.appInForeground() || !settings.settings.first().notifications.importsEnabled) return
        notifier.post(Channel.IMPORTS, KEY_PROBLEM_ID, context.getString(R.string.import_needs_hand), context.getString(R.string.import_key_problem), OpenExtra.aiSettings())
    }

    /** The item was dealt with in the app: what's left would lead nowhere. */
    fun clear(id: String) = notifier.cancel(id)

    private companion object {
        /** One notification for every import a key problem stops, as Forkcast has one. */
        const val KEY_PROBLEM_ID = "ai-key-problem"
    }

    private suspend fun post(job: ImportJob, title: String, text: String, open: String) {
        if (notifier.appInForeground() || !settings.settings.first().notifications.importsEnabled) return
        notifier.post(Channel.IMPORTS, job.id, title, text, open)
    }
}
