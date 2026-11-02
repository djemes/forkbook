package app.forkbook.ui.imports

import android.content.res.Resources
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import app.forkbook.R
import app.forkbook.core.data.ai.AiErrorCodes
import app.forkbook.core.model.AttemptRecord
import app.forkbook.core.model.ImportJob
import app.forkbook.core.model.ImportProblem
import app.forkbook.ui.ai.aiErrorMessage
import app.forkbook.ui.format.clockFormatter
import app.forkbook.ui.format.formatEpoch

// What an import's status card says, in plain words (planning/DESIGN.md §9, Forkcast's `stageText`).

internal class CardWords(@param:DrawableRes val icon: Int, val headline: String, val body: String?)

@Composable
internal fun words(stage: ImportStage, job: ImportJob, now: Long): CardWords {
    val res = LocalResources.current
    val clock = clockFormatter()
    val waitIcon = R.drawable.ic_pause_circle
    return when (stage) {
        ImportStage.Working -> CardWords(R.drawable.ic_schedule, stringResource(R.string.imports_working), stringResource(R.string.imports_working_body))
        ImportStage.Starting -> CardWords(R.drawable.ic_auto_awesome, stringResource(R.string.imports_starting), stringResource(R.string.imports_starting_body))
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
            job.draft?.aiService?.let { stringResource(R.string.imports_ready_ai_body, it) } ?: stringResource(R.string.imports_ready_body),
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
        ImportProblem.NO_RECIPE -> stringResource(R.string.imports_no_recipe) to stringResource(R.string.imports_no_recipe_body)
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
private const val BAD_REQUEST = 400
private const val MS_PER_SECOND = 1000
private const val SECONDS_PER_MINUTE = 60
