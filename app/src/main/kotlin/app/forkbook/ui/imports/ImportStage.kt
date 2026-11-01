package app.forkbook.ui.imports

import app.forkbook.core.importer.ImportPolicy
import app.forkbook.core.model.ImportJob
import app.forkbook.core.model.ImportProblem
import app.forkbook.core.model.ImportStatus
import app.forkbook.ui.help.HelpEntry

/**
 * One plain status for an import at a time (planning/DESIGN.md §9), the way Forkcast's `EstimateStage` does for an
 * estimate. Pure, from the stored row, so it's unit-tested.
 */
sealed interface ImportStage {
    data object Working : ImportStage

    data object WaitingForConnection : ImportStage

    /** A try failed; the next is at [nextAtMs]. [attempt] of [maxAttempts] done. */
    data class TryingAgain(val attempt: Int, val maxAttempts: Int, val nextAtMs: Long) : ImportStage

    /** Needs words from the user: [problem] says why. */
    data class NeedsText(val problem: ImportProblem) : ImportStage

    data object Ready : ImportStage

    data class Failed(val problem: ImportProblem) : ImportStage

    companion object {
        fun of(job: ImportJob): ImportStage {
            val next = job.nextTryAt
            return when (job.status) {
                ImportStatus.QUEUED -> if (next != null) TryingAgain(job.tries, ImportPolicy.MAX_TRIES, next) else Working
                ImportStatus.FETCHING -> Working
                ImportStatus.WAITING_NETWORK -> WaitingForConnection
                ImportStatus.NEEDS_INPUT -> NeedsText(job.problem ?: ImportProblem.CAPTION_HIDDEN)
                ImportStatus.READY_FOR_REVIEW, ImportStatus.SAVED -> Ready
                ImportStatus.FAILED, ImportStatus.DISCARDED -> Failed(job.problem ?: ImportProblem.UNREACHABLE)
            }
        }
    }
}

/** Every problem has a Help entry; the `when` has no `else`, so a new one doesn't compile without one (HELP-2). */
fun ImportProblem.help(): HelpEntry = when (this) {
    ImportProblem.UNREACHABLE -> HelpEntry.IMPORT_UNREACHABLE
    ImportProblem.REFUSED -> HelpEntry.IMPORT_REFUSED
    ImportProblem.NOT_A_PAGE, ImportProblem.NO_RECIPE -> HelpEntry.IMPORT_NO_RECIPE
    ImportProblem.CAPTION_HIDDEN -> HelpEntry.IMPORT_INSTAGRAM
    ImportProblem.POST_HAS_NO_RECIPE -> HelpEntry.IMPORT_FULL_RECIPE
}
