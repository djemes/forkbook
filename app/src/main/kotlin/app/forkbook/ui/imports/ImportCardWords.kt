package app.forkbook.ui.imports

import android.content.res.Resources
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import app.forkbook.R
import app.forkbook.core.data.ai.AiErrorCodes
import app.forkbook.core.model.AttemptRecord
import app.forkbook.core.model.CookbookLimits
import app.forkbook.core.model.ImportJob
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.ImportProblem
import app.forkbook.core.model.PictureState
import app.forkbook.ui.ai.aiErrorMessage
import app.forkbook.ui.format.clockFormatter
import app.forkbook.ui.format.formatEpoch

// What an import's status card says, in plain words (planning/DESIGN.md §9, Forkcast's `stageText`).

internal class CardWords(@param:DrawableRes val icon: Int, val headline: String, val body: String?)

@Composable
internal fun words(stage: ImportStage, job: ImportJob, now: Long, book: BookProgress = BookProgress()): CardWords {
    val res = LocalResources.current
    val clock = clockFormatter()
    val waitIcon = R.drawable.ic_pause_circle
    return when (stage) {
        ImportStage.Working -> CardWords(R.drawable.ic_schedule, stringResource(R.string.imports_working), stringResource(R.string.imports_working_body))
        is ImportStage.ReadingBook -> if (job.kind == ImportKind.IMAGE) {
            CardWords(
                R.drawable.ic_photo_camera,
                stringResource(R.string.imports_reading_photos),
                stage.count?.let { stringResource(R.string.imports_reading_photos_pages, count(minOf(stage.read + 1, it)), count(it)) }
                    ?: stringResource(R.string.imports_reading_book_opening),
            )
        } else {
            CardWords(
                R.drawable.ic_picture_as_pdf,
                stringResource(R.string.imports_reading_book),
                stage.count?.let { stringResource(R.string.imports_reading_book_pages, count(minOf(stage.read + 1, it)), count(it)) }
                    ?: stringResource(R.string.imports_reading_book_opening),
            )
        }
        ImportStage.Book -> bookWords(job, book, res)
        is ImportStage.Pictures -> CardWords(
            R.drawable.ic_image,
            stringResource(R.string.imports_pictures),
            stringResource(R.string.imports_pictures_progress, count(stage.done), count(stage.total)),
        )
        is ImportStage.Videos -> CardWords(
            R.drawable.ic_videocam,
            stringResource(R.string.imports_videos),
            stringResource(R.string.imports_pictures_progress, count(stage.done), count(stage.total)),
        )
        ImportStage.Starting -> CardWords(
            R.drawable.ic_auto_awesome,
            stringResource(R.string.imports_starting),
            // A cookbook's recipes take turns (ImportPolicy.BATCH_PACE_MS).
            stringResource(if (job.parentJobId != null) R.string.imports_book_in_turn else R.string.imports_starting_body),
        )
        is ImportStage.Asking -> {
            val who = stage.service ?: stringResource(R.string.imports_the_ai)
            val headline = when {
                stage.after != null -> stringResource(R.string.imports_trying_service, who)
                stage.sent -> stringResource(R.string.imports_waiting_for, who, elapsed(now - (stage.sinceMs ?: now)))
                else -> stringResource(R.string.imports_sending, who)
            }
            CardWords(R.drawable.ic_auto_awesome, headline, stage.after?.let { attemptReason(res, it) })
        }
        ImportStage.Matching -> CardWords(R.drawable.ic_auto_awesome, stringResource(R.string.imports_matching), null)
        ImportStage.WaitingForConnection -> CardWords(R.drawable.ic_schedule, stringResource(R.string.imports_offline), stringResource(R.string.imports_offline_body))
        is ImportStage.TryingAgain -> {
            val last = stage.last
            if (last == null) {
                CardWords(
                    R.drawable.ic_schedule,
                    stringResource(R.string.imports_trying_again),
                    stringResource(R.string.imports_trying_again_body, stage.attempt, stage.maxAttempts, clock.formatEpoch(stage.nextAtMs)),
                )
            } else {
                val lines = listOf(attemptReason(res, last), stringResource(R.string.imports_retry_when, stage.attempt, stage.maxAttempts, clock.formatEpoch(stage.nextAtMs)))
                CardWords(waitIcon, stringResource(R.string.imports_retry_waiting), lines.joinToString("\n"))
            }
        }
        is ImportStage.LimitWaiting -> {
            val lines = listOfNotNull(stage.last?.let { attemptReason(res, it) }, stringResource(R.string.imports_limit_when, clock.formatEpoch(stage.nextAtMs)))
            CardWords(waitIcon, stringResource(R.string.imports_limit), lines.joinToString("\n"))
        }
        ImportStage.Ready -> CardWords(
            R.drawable.ic_check_circle,
            job.draft?.title ?: stringResource(R.string.imports_ready_untitled),
            job.draft?.aiService?.let {
                val words = when (job.kind) {
                    ImportKind.WRITE -> R.string.imports_ready_written_body
                    ImportKind.ADAPT -> R.string.imports_ready_adapted_body
                    else -> R.string.imports_ready_ai_body
                }
                stringResource(words, it)
            } ?: stringResource(R.string.imports_ready_body),
        )
        is ImportStage.NeedsText -> problemWords(stage.problem, job, res)
        is ImportStage.Failed -> problemWords(stage.problem, job, res)
    }
}

@Composable
private fun problemWords(problem: ImportProblem, job: ImportJob, res: Resources): CardWords {
    val (headline, body) = when (problem) {
        ImportProblem.UNREACHABLE -> stringResource(R.string.imports_unreachable) to stringResource(R.string.imports_unreachable_body)
        ImportProblem.REFUSED -> stringResource(R.string.imports_refused) to stringResource(R.string.imports_refused_body)
        ImportProblem.NOT_A_PAGE -> stringResource(R.string.imports_not_a_page) to stringResource(R.string.imports_not_a_page_body)
        ImportProblem.NO_RECIPE -> when (job.kind) {
            ImportKind.PDF -> stringResource(R.string.imports_pdf_no_recipe) to stringResource(R.string.imports_pdf_no_recipe_body)
            ImportKind.IMAGE -> stringResource(R.string.imports_photos_no_recipe) to stringResource(R.string.imports_photos_no_recipe_body)
            else -> stringResource(R.string.imports_no_recipe) to stringResource(R.string.imports_no_recipe_body)
        }
        ImportProblem.PDF_LOCKED -> stringResource(R.string.imports_pdf_locked) to stringResource(R.string.imports_pdf_locked_body)
        ImportProblem.PDF_UNREADABLE -> stringResource(R.string.imports_pdf_unreadable) to stringResource(R.string.imports_pdf_unreadable_body)
        ImportProblem.PHOTOS_UNREADABLE -> stringResource(R.string.imports_photos_unreadable) to stringResource(R.string.imports_photos_unreadable_body)
        ImportProblem.PICTURES_FAILED -> job.pictures.count { it.state == PictureState.FAILED }.let { n ->
            res.getQuantityString(R.plurals.imports_pictures_failed, n, n) to
                stringResource(if (n == 1) R.string.imports_picture_failed_body else R.string.imports_pictures_failed_body)
        }
        ImportProblem.PDF_TOO_LARGE -> stringResource(R.string.imports_pdf_too_large) to
            stringResource(R.string.imports_pdf_too_large_body, count(CookbookLimits.MAX_PAGES), count(CookbookLimits.MAX_BYTES / BYTES_PER_MB))
        ImportProblem.CAPTION_HIDDEN -> stringResource(R.string.imports_caption_hidden) to stringResource(R.string.imports_caption_hidden_body)
        ImportProblem.POST_HAS_NO_RECIPE -> stringResource(R.string.imports_post_no_recipe) to stringResource(R.string.imports_post_no_recipe_body)
        ImportProblem.STOPPED -> stringResource(R.string.imports_stopped) to stringResource(R.string.imports_stopped_body)
        ImportProblem.AI_NEEDS_PERMISSION -> stringResource(R.string.imports_permission) to
            stringResource(R.string.imports_permission_body, job.aiErrorService ?: stringResource(R.string.ai_name_unknown))
        ImportProblem.AI_FAILED -> stringResource(R.string.imports_ai_failed) to when (job.aiError) {
            AiErrorCodes.NO_SERVICE -> stringResource(R.string.imports_ai_no_service)
            else -> res.aiErrorMessage(aiErrorFromCode(job.aiError, job.aiErrorDetail), job.aiErrorService ?: stringResource(R.string.ai_name_unknown))
        }
    }
    return CardWords(if (problem == ImportProblem.AI_FAILED || problem == ImportProblem.STOPPED) R.drawable.ic_error else R.drawable.ic_notifications, headline, body)
}

/** Where a cookbook's imported recipes are, from the Imports list. */
data class BookProgress(val ready: Int = 0, val reading: Int = 0, val needHand: Int = 0) {
    companion object {
        fun of(children: List<ImportJob>) = BookProgress(
            ready = children.count { ImportStage.of(it) == ImportStage.Ready },
            reading = children.count { ImportStage.of(it).let { s -> s !is ImportStage.Failed && s !is ImportStage.NeedsText && s != ImportStage.Ready } },
            needHand = children.count { ImportStage.of(it).let { s -> s is ImportStage.Failed || s is ImportStage.NeedsText } },
        )
    }
}

/**
 * A cookbook's card: before the checklist, how many recipes were found; after, where its recipes are, one line each,
 * since a line per count reads the same in every language.
 */
@Composable
private fun bookWords(job: ImportJob, progress: BookProgress, res: Resources): CardWords {
    val imported = job.candidates.mapNotNull { it.childId }
    val left = job.candidates.size - imported.size
    if (imported.isEmpty()) {
        val n = job.candidates.size
        return CardWords(
            R.drawable.ic_menu_book,
            res.getQuantityString(R.plurals.imports_book_found, n, n),
            job.bookTitle?.let { stringResource(R.string.imports_book_found_in, it) } ?: stringResource(R.string.imports_book_found_body),
        )
    }
    val lines = listOfNotNull(
        progress.ready.takeIf { it > 0 }?.let { stringResource(R.string.imports_book_ready, count(it)) },
        progress.reading.takeIf { it > 0 }?.let { stringResource(R.string.imports_book_reading, count(it)) },
        progress.needHand.takeIf { it > 0 }?.let { stringResource(R.string.imports_book_hand, count(it)) },
        left.takeIf { it > 0 }?.let { res.getQuantityString(R.plurals.imports_book_left, it, it) },
    )
    return CardWords(R.drawable.ic_menu_book, job.bookTitle ?: stringResource(R.string.imports_book_untitled), lines.joinToString("\n").ifEmpty { null })
}

/** Numbers in words go through the locale's formatter: "1,000" in English, "1.000" in Portuguese (CLAUDE.md rule 7). */
@Composable
internal fun count(n: Number): String = java.text.NumberFormat.getIntegerInstance(LocalConfiguration.current.locales[0]).format(n)

/** "Gemini 3.8 Flash took too long (no answer in 1:15)", "Gemini 3.8 Flash: daily limit reached". Forkcast's words. */
fun attemptReason(res: Resources, a: AttemptRecord): String {
    val who = a.serviceName
    return when (a.result) {
        AttemptRecord.OK -> res.getString(R.string.attempt_ok, who, elapsed(a.durationMs))
        "Timeout" -> res.getString(R.string.attempt_timeout, who, elapsed(a.durationMs))
        AiErrorCodes.RATE_LIMITED -> res.getString(R.string.attempt_rate_limited, who)
        AiErrorCodes.QUOTA -> res.getString(R.string.attempt_quota, who)
        "Server" -> res.getString(R.string.attempt_server, who, a.httpStatus ?: SERVER_ERROR)
        AiErrorCodes.NETWORK -> res.getString(R.string.attempt_network)
        AiErrorCodes.INVALID_KEY -> res.getString(R.string.attempt_key, who)
        "ModelNotFound" -> res.getString(R.string.attempt_model, who, a.model)
        "ContentRefused" -> res.getString(R.string.attempt_refused, who)
        "BadResponse" -> res.getString(R.string.attempt_bad, who)
        else -> res.getString(R.string.attempt_rejected, who, a.httpStatus ?: BAD_REQUEST)
    }
}

/** "0:42", "2:00". Digits and a colon read the same in every language. */
fun elapsed(ms: Long): String {
    val s = (ms / MS_PER_SECOND).coerceAtLeast(0)
    return "%d:%02d".format(s / SECONDS_PER_MINUTE, s % SECONDS_PER_MINUTE)
}

private const val SERVER_ERROR = 500
private const val BYTES_PER_MB = 1024 * 1024
private const val BAD_REQUEST = 400
private const val MS_PER_SECOND = 1000
private const val SECONDS_PER_MINUTE = 60
