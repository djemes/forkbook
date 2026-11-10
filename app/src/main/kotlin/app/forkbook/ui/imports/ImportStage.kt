package app.forkbook.ui.imports

import app.forkbook.core.data.ai.AiErrorCodes
import app.forkbook.core.importer.ImportPolicy
import app.forkbook.core.model.AiStep
import app.forkbook.core.model.AttemptRecord
import app.forkbook.core.model.ImportJob
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.ImportPhase
import app.forkbook.core.model.ImportProblem
import app.forkbook.core.model.ImportStatus
import app.forkbook.core.model.PictureState
import app.forkbook.core.model.VideoFindState
import app.forkbook.core.network.ai.AiError
import app.forkbook.ui.help.HelpEntry
import app.forkbook.ui.help.HelpLinks

/**
 * One plain status for an import at a time (planning/DESIGN.md §9), Forkcast's `EstimateStage`: "Sending → Waiting for
 * Gemini → Waiting to retry → Trying the next service → Done, or Failed". Pure, from the stored row, so it's unit-tested.
 */
sealed interface ImportStage {
    /** Reading the page or the post: no AI involved yet. */
    data object Working : ImportStage

    /** Reading a PDF's pages on the phone: [read] of [count], once the count is known (IMP-8). */
    data class ReadingBook(val read: Int, val count: Int?) : ImportStage

    /** A cookbook's recipes are found: the checklist, then its recipes' progress. */
    data object Book : ImportStage

    /** Downloading the pictures of recipes just added from a file: [done] of [total] (Phase 8.10). */
    data class Pictures(val done: Int, val total: Int) : ImportStage

    /** "Find videos for my recipes": [done] of [total] recipes' pages looked at (Phase 8.15). */
    data class Videos(val done: Int, val total: Int) : ImportStage

    /** Queued for an AI: it runs once there's a connection. */
    data object Starting : ImportStage

    /**
     * Talking to [service]: [sent] = the request is out and the answer awaited, since [sinceMs]. [after] is the service
     * that failed just before in this try ("Trying Gemini 3.8 Flash").
     */
    data class Asking(val service: String?, val sent: Boolean, val sinceMs: Long?, val after: AttemptRecord?) : ImportStage

    /** The recipe is read; its ingredients are being matched to foods. */
    data object Matching : ImportStage

    /** A try failed; the next is at [nextAtMs]. [attempt] of [maxAttempts] done. [last] is the AI's last failure, if any. */
    data class TryingAgain(val attempt: Int, val maxAttempts: Int, val nextAtMs: Long, val last: AttemptRecord?) : ImportStage

    /** Every AI service is at its limit until [nextAtMs]. */
    data class LimitWaiting(val nextAtMs: Long, val last: AttemptRecord?) : ImportStage

    data object WaitingForConnection : ImportStage

    /** Needs words or a choice from the user: [problem] says why. */
    data class NeedsText(val problem: ImportProblem) : ImportStage

    data object Ready : ImportStage

    /** Stopped: [problem] says why; [tried] is what this run asked an AI, oldest first. */
    data class Failed(val problem: ImportProblem, val tried: List<AttemptRecord> = emptyList()) : ImportStage

    /** Steps of an AI run for the labeled progress line: 1 send, 2 answer, 3 match. Null when not on one. */
    val step: Int?
        get() = when (this) {
            Starting -> 1
            is Asking -> if (sent) 2 else 1
            Matching -> STEPS
            else -> null
        }

    /** Forkcast offers "Add backup model" when an estimate failed or waits on a limit or a retry. */
    val offersBackup: Boolean
        get() = this is Failed || this is LimitWaiting || this is TryingAgain

    companion object {
        const val STEPS = 3

        @Suppress("CyclomaticComplexMethod") // One branch per stored status and phase, as Forkcast's EstimateStage.of.
        fun of(job: ImportJob): ImportStage {
            val thisRun = job.attempts.filter { it.atMs >= job.runStart }
            val lastFailure = thisRun.lastOrNull { !it.ok }
            val next = job.nextTryAt
            if (job.readingBook && job.status in BOOK_READING) return ReadingBook(job.pagesRead, job.pageCount)
            if (job.kind == ImportKind.PICTURES && job.status in PICTURES_RUNNING) {
                return Pictures(job.pictures.count { it.state != PictureState.WAITING }, job.pictures.size)
            }
            if (job.kind == ImportKind.VIDEOS && job.status in PICTURES_RUNNING) {
                return Videos(job.videos.count { it.state != VideoFindState.WAITING }, job.videos.size)
            }
            return when (job.status) {
                ImportStatus.CANDIDATES_READY -> Book
                ImportStatus.FETCHING -> when (job.phase) {
                    ImportPhase.MATCHING -> Matching
                    ImportPhase.WAITING -> Asking(job.activeService, sent = true, sinceMs = job.phaseSince, after = earlierFailure(thisRun, job))
                    ImportPhase.SENDING -> Asking(job.activeService, sent = false, sinceMs = job.phaseSince, after = earlierFailure(thisRun, job))
                    null -> Working
                }
                ImportStatus.QUEUED -> when {
                    next != null -> TryingAgain(job.tries, ImportPolicy.MAX_TRIES, next, lastFailure.takeIf { job.aiStep != null })
                    job.aiStep != null -> Starting
                    else -> Working
                }
                ImportStatus.WAITING_NETWORK -> WaitingForConnection
                ImportStatus.WAITING_AI_QUOTA -> LimitWaiting(next ?: job.runStart, lastFailure)
                ImportStatus.NEEDS_INPUT -> NeedsText(job.problem ?: ImportProblem.CAPTION_HIDDEN)
                ImportStatus.READY_FOR_REVIEW, ImportStatus.SAVED -> Ready
                ImportStatus.FAILED, ImportStatus.DISCARDED -> Failed(job.problem ?: ImportProblem.UNREACHABLE, thisRun)
            }
        }

        private val BOOK_READING = setOf(ImportStatus.QUEUED, ImportStatus.FETCHING, ImportStatus.WAITING_NETWORK)
        private val PICTURES_RUNNING = setOf(ImportStatus.QUEUED, ImportStatus.FETCHING)

        /** A failure from another service earlier in the same try: the chain moved on from it. */
        private fun earlierFailure(thisRun: List<AttemptRecord>, job: ImportJob): AttemptRecord? =
            thisRun.lastOrNull()?.takeIf { !it.ok && job.activeService != null && it.serviceName != job.activeService }
    }
}

/**
 * Whether the AI step's words can go to review as they are: a caption, a paste, a correction, or a written or adapted
 * recipe not yet made to fit. A page's text can't, a recipe still to be written has nothing to review, and one still to
 * be adapted is the original, already in the Library.
 */
val ImportJob.canReviewWithoutAi: Boolean
    get() = aiStep != null && aiStep !in setOf(AiStep.PARSE_PAGE, AiStep.FIND_SOURCE, AiStep.WRITE, AiStep.ADAPT)

/** Whether "Edit and retry" makes sense: words the user can see and fix (a request included), not a whole page. */
val ImportJob.canEditWords: Boolean
    get() = aiStep == AiStep.PARSE_TEXT || aiStep == AiStep.PARSE_CAPTION || aiStep == AiStep.FILL || aiStep == AiStep.WRITE

/** A stored error code back as the error it was, for its words and its Help entry. Forkcast's `errorFromCode`. */
fun aiErrorFromCode(code: String?, detail: String?): AiError? = when (code) {
    null, AiErrorCodes.NO_SERVICE -> null
    AiErrorCodes.INVALID_KEY -> AiError.InvalidKey(detail)
    AiErrorCodes.RATE_LIMITED -> AiError.RateLimited(null)
    AiErrorCodes.QUOTA -> AiError.QuotaExhausted(null)
    "ModelNotFound" -> AiError.ModelNotFound(detail?.substringAfter(": ").orEmpty())
    "ContentRefused" -> AiError.ContentRefused()
    "InvalidRequest" -> AiError.InvalidRequest(detail)
    AiErrorCodes.NETWORK -> AiError.Network()
    "Timeout" -> AiError.Timeout()
    "Server" -> AiError.Server(detail?.filter { it.isDigit() }?.take(SERVER_CODE_DIGITS)?.toIntOrNull() ?: SERVER_ERROR)
    "NoConsent" -> AiError.NoConsent()
    else -> AiError.BadResponse(null)
}

private const val SERVER_CODE_DIGITS = 3
private const val SERVER_ERROR = 500

/** Every problem has a Help entry; the `when` has no `else`, so a new one doesn't compile without one (HELP-2). */
fun ImportJob.help(problem: ImportProblem): HelpEntry = when (problem) {
    ImportProblem.UNREACHABLE -> HelpEntry.IMPORT_UNREACHABLE
    ImportProblem.REFUSED -> HelpEntry.IMPORT_REFUSED
    ImportProblem.NOT_A_PAGE -> HelpEntry.IMPORT_NO_RECIPE
    ImportProblem.NO_RECIPE -> noRecipeHelp(kind)
    ImportProblem.CAPTION_HIDDEN -> HelpEntry.IMPORT_INSTAGRAM
    ImportProblem.POST_HAS_NO_RECIPE -> HelpEntry.IMPORT_FULL_RECIPE
    ImportProblem.AI_FAILED -> aiErrorFromCode(aiError, aiErrorDetail)?.let(HelpLinks::ai) ?: HelpEntry.AI_KEY_REJECTED
    ImportProblem.AI_NEEDS_PERMISSION -> HelpEntry.PRIVACY_AI
    ImportProblem.STOPPED -> HelpEntry.IMPORT_STOPPED
    ImportProblem.PDF_LOCKED, ImportProblem.PDF_UNREADABLE, ImportProblem.PDF_TOO_LARGE -> HelpEntry.IMPORT_PDF
    ImportProblem.PHOTOS_UNREADABLE -> HelpEntry.IMPORT_PHOTOS
    ImportProblem.PICTURES_FAILED -> HelpEntry.IMPORT_PICTURES
}

/** A book's Help says how to get its pages read; a page's, where else the recipe may be. */
private fun noRecipeHelp(kind: ImportKind): HelpEntry = when (kind) {
    ImportKind.PDF -> HelpEntry.IMPORT_PDF
    ImportKind.IMAGE -> HelpEntry.IMPORT_PHOTOS
    else -> HelpEntry.IMPORT_NO_RECIPE
}

/** The Help entry for an AI wait, so its "Help" explains what to do. */
fun ImportStage.waitHelp(): HelpEntry? = when (this) {
    is ImportStage.LimitWaiting -> HelpEntry.AI_LIMITS
    is ImportStage.TryingAgain -> last?.let { HelpLinks.ai(aiErrorFromCode(it.result, it.message)) }
    is ImportStage.Pictures -> HelpEntry.IMPORT_PICTURES
    is ImportStage.Videos -> HelpEntry.RECIPE_VIDEO
    else -> null
}
