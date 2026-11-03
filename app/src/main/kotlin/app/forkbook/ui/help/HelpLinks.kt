package app.forkbook.ui.help

import app.forkbook.core.data.backup.RejectReason
import app.forkbook.core.data.backup.folder.FolderProblem
import app.forkbook.core.data.settings.CheckFailure
import app.forkbook.core.network.FoodApiError
import app.forkbook.core.network.ai.AiError
import app.forkbook.core.network.update.UpdateError
import app.forkbook.ui.nutrition.OnlineProblem

/**
 * Which help entry explains each error the app can show (HELP-2). The `when`s have no `else` where the type is
 * sealed, so a new error doesn't compile until it has an entry.
 */
object HelpLinks {

    fun food(error: FoodApiError): HelpEntry = when (error) {
        is FoodApiError.InvalidKey -> HelpEntry.FOOD_USDA_KEY
        is FoodApiError.Offline, is FoodApiError.RateLimited, is FoodApiError.Server, is FoodApiError.BadResponse -> HelpEntry.FOOD_SEARCH_FAILED
    }

    /** A problem the match picker shows. */
    fun online(problem: OnlineProblem): HelpEntry = when (problem) {
        OnlineProblem.INVALID_KEY -> HelpEntry.FOOD_USDA_KEY
        OnlineProblem.OFFLINE, OnlineProblem.RATE_LIMITED, OnlineProblem.SERVER -> HelpEntry.FOOD_SEARCH_FAILED
    }

    /** As in Forkcast. */
    fun ai(error: AiError): HelpEntry = when (error) {
        is AiError.InvalidKey -> if (error.missing || error.message?.contains(AiError.NO_KEY) == true) HelpEntry.AI_NOT_SET_UP else HelpEntry.AI_KEY_REJECTED
        is AiError.RateLimited, is AiError.QuotaExhausted -> HelpEntry.AI_LIMITS
        is AiError.ModelNotFound -> HelpEntry.AI_MODEL
        is AiError.ContentRefused, is AiError.BadResponse, is AiError.InvalidRequest -> HelpEntry.AI_ODD_ANSWER
        is AiError.Network, is AiError.Timeout, is AiError.Server -> HelpEntry.AI_CONNECTION
        is AiError.NoConsent -> HelpEntry.PRIVACY_AI
    }

    /** Any error a test or check returned; one that isn't an [AiError] is the service answering oddly. */
    fun ai(error: Throwable?): HelpEntry = (error as? AiError)?.let { ai(it) } ?: HelpEntry.AI_ODD_ANSWER

    /** A remembered test result (Settings › AI services' "Last test failed"). */
    fun check(failure: CheckFailure?): HelpEntry = when (failure) {
        CheckFailure.KEY -> HelpEntry.AI_KEY_REJECTED
        CheckFailure.QUOTA -> HelpEntry.AI_LIMITS
        CheckFailure.MODEL -> HelpEntry.AI_MODEL
        CheckFailure.NETWORK -> HelpEntry.AI_CONNECTION
        CheckFailure.OTHER, null -> HelpEntry.AI_ODD_ANSWER
    }

    /** An automatic backup that didn't happen, as in Forkcast. */
    fun folder(problem: FolderProblem): HelpEntry = when (problem) {
        FolderProblem.NO_FOLDER, FolderProblem.FOLDER_LOST, FolderProblem.WRITE_FAILED -> HelpEntry.BACKUP_AUTO_FAILED
        FolderProblem.PASSWORD_MISSING -> HelpEntry.BACKUP_PASSWORD
    }

    /** A check or download that didn't work (Settings › Updates), as in Forkcast. */
    fun update(error: UpdateError): HelpEntry = when (error) {
        is UpdateError.Offline, is UpdateError.TokenRejected, is UpdateError.NoRelease, is UpdateError.RateLimited,
        is UpdateError.Http, is UpdateError.WrongDownload,
        -> HelpEntry.UPDATE_CHECK_FAILED
    }

    /** A backup that can't be restored, as in Forkcast. */
    fun restore(reason: RejectReason): HelpEntry = when (reason) {
        RejectReason.UNREADABLE, RejectReason.NOT_FORKBOOK, RejectReason.NEWER_VERSION, RejectReason.OLD_VERSION -> HelpEntry.BACKUP_RESTORE_FAILED
    }
}
