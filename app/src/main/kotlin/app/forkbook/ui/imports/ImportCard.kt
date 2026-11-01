package app.forkbook.ui.imports

import android.content.res.Resources
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.data.ai.AiErrorCodes
import app.forkbook.core.data.ai.BackupOffer
import app.forkbook.core.model.AiProfile
import app.forkbook.core.model.AttemptRecord
import app.forkbook.core.model.ImportJob
import app.forkbook.core.model.ImportProblem
import app.forkbook.ui.ai.BackupModelCard
import app.forkbook.ui.ai.aiErrorMessage
import app.forkbook.ui.format.clockFormatter
import app.forkbook.ui.format.formatEpoch
import app.forkbook.ui.help.HelpLink
import app.forkbook.ui.theme.ForkbookTheme
import kotlinx.coroutines.delay

/** What the AI side of a card needs: the services to pick from, the backup offer, who's waiting for permission. */
data class ImportAiState(
    val services: List<AiProfile> = emptyList(),
    val backupOffer: BackupOffer? = null,
)

/** What a card's buttons do. */
data class ImportActions(
    val onReview: (String) -> Unit = {},
    val onRetry: (String) -> Unit = {},
    val onDiscard: (String) -> Unit = {},
    val onProvideText: (String, String) -> Unit = { _, _ -> },
    val onUseWhatsThere: (String) -> Unit = {},
    val onFindFullRecipe: (String) -> Unit = {},
    val onRetryWith: (String, String) -> Unit = { _, _ -> },
    val onEditAndRetry: (String, String) -> Unit = { _, _ -> },
    val onReviewWithoutAi: (String) -> Unit = {},
    val onAllow: (String) -> Unit = {},
    val onAddBackup: () -> Unit = {},
)

/**
 * One import's status card, Forkcast's `StatusCard` with its actions (planning/DESIGN.md §9): an icon, a headline, one
 * or two plain lines, the labeled steps while an AI works, what was tried when it failed, full-width actions, and
 * Details for troubleshooting. [discardable] is false on the review, where ⋮ has Discard.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ImportCard(job: ImportJob, actions: ImportActions, ai: ImportAiState = ImportAiState(), discardable: Boolean = true) {
    val stage = ImportStage.of(job)
    val colors = MaterialTheme.colorScheme
    val failed = stage is ImportStage.Failed
    val container = if (failed) colors.errorContainer else colors.surfaceContainerLow
    val content = if (failed) colors.onErrorContainer else colors.onSurface
    // The clock for "Waiting for Gemini · 0:12": ticks only while an AI is being asked.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(stage is ImportStage.Asking) {
        while (stage is ImportStage.Asking) {
            now = System.currentTimeMillis()
            delay(TICK_MS)
        }
    }
    val words = words(stage, job, now)
    var paste by rememberSaveable { mutableStateOf(false) }
    val uri = LocalUriHandler.current
    CompositionLocalProvider(LocalContentColor provides content) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().background(container, RoundedCornerShape(CORNER)).padding(16.dp),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(painterResource(words.icon), contentDescription = null)
                    Text(words.headline, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).semantics { heading() })
                    if (stage == ImportStage.Ready && job.draft?.aiService != null) AiReviewBadge()
                }
                words.body?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                if (stage == ImportStage.Working) LinearProgressIndicator(Modifier.fillMaxWidth())
                stage.step?.let { Steps(it) }
                if (stage is ImportStage.Failed && stage.tried.isNotEmpty()) Tried(stage.tried)
            }
            val problem = (stage as? ImportStage.Failed)?.problem ?: (stage as? ImportStage.NeedsText)?.problem
            if (stage == ImportStage.Ready) Wide(R.string.imports_review, primary = true) { actions.onReview(job.id) }
            if (job.aiStep != null && problem != ImportProblem.AI_NEEDS_PERMISSION && stage != ImportStage.Ready) {
                AiFixes(job, stage, actions, ai, onPaste = { paste = true }, onOpen = { uri.openUri(job.input) })
            } else {
                problem?.let {
                    Fixes(job, it, actions, onPaste = { paste = true }, onOpen = { uri.openUri(job.input) }, onSearch = { uri.openUri(fullRecipeSearch(job)) })
                }
            }
            var details by rememberSaveable { mutableStateOf(false) }
            val detailsAction = stringResource(if (details) R.string.details_hide else R.string.details_show)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = { details = !details },
                    modifier = Modifier.heightIn(min = 48.dp).semantics { onClick(label = detailsAction, action = null) },
                ) {
                    Text(stringResource(R.string.imports_details), color = content)
                }
                (problem?.let { job.help(it) } ?: stage.waitHelp())?.let { HelpLink(it, color = content) }
                if (discardable) {
                    TextButton(onClick = { actions.onDiscard(job.id) }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.imports_discard), color = content)
                    }
                }
            }
            AnimatedVisibility(details) { Details(job) }
        }
    }
    if (paste) {
        PasteTextDialog(
            title = stringResource(R.string.imports_paste_title),
            label = stringResource(R.string.imports_paste_label),
            onDismiss = { paste = false },
            onSave = {
                paste = false
                actions.onProvideText(job.id, it)
            },
        )
    }
}

/** `AI·review`, Forkcast's `SourceBadge` for an unreviewed AI entry: tiny text in an apricot outline, until Save. */
@Composable
fun AiReviewBadge() {
    Text(
        stringResource(R.string.badge_ai_review),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .border(1.dp, ForkbookTheme.colors.apricot, RoundedCornerShape(PERCENT_ROUND))
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

/** Determinate: which of the three steps it's on, with the steps named under the line, then "You can leave". */
@Composable
private fun Steps(step: Int) {
    LinearProgressIndicator(progress = { (step - HALF) / ImportStage.STEPS }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
    Row(Modifier.fillMaxWidth()) {
        listOf(R.string.imports_step_send, R.string.imports_step_answer, R.string.imports_step_match).forEachIndexed { i, label ->
            Text(
                stringResource(label),
                style = MaterialTheme.typography.labelSmall,
                color = if (i + 1 == step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = when (i) {
                    0 -> TextAlign.Start
                    1 -> TextAlign.Center
                    else -> TextAlign.End
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
    Text(stringResource(R.string.imports_leave_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Tried(tried: List<AttemptRecord>) {
    val res = LocalResources.current
    val clock = clockFormatter()
    Text(stringResource(R.string.imports_tried), style = MaterialTheme.typography.labelLarge)
    tried.forEach { a ->
        Text(BULLET + res.getString(R.string.imports_tried_line, clock.formatEpoch(a.atMs), attemptReason(res, a)), style = MaterialTheme.typography.bodySmall)
    }
}

/**
 * What can be done while an AI step isn't finished (Forkcast's `EstimateActions`): Retry now, Try with another AI
 * service, Edit and retry, the way round AI, and Add backup model. None of them while a request is out.
 */
@Composable
private fun AiFixes(job: ImportJob, stage: ImportStage, actions: ImportActions, ai: ImportAiState, onPaste: () -> Unit, onOpen: () -> Unit) {
    var pick by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf(false) }
    val running = stage is ImportStage.Asking || stage == ImportStage.Matching || stage == ImportStage.Working
    if (!running) {
        Wide(R.string.imports_retry, primary = true) { actions.onRetry(job.id) }
        if (ai.services.size > 1) Wide(R.string.imports_try_other) { pick = true }
        if (job.canEditWords) Wide(R.string.imports_edit_retry) { edit = true }
    }
    if (job.canReviewWithoutAi) {
        Wide(R.string.imports_review_without_ai) { actions.onReviewWithoutAi(job.id) }
    } else {
        Wide(R.string.imports_paste_recipe, onClick = onPaste)
        Wide(R.string.imports_open_page, onClick = onOpen)
    }
    val offer = ai.backupOffer
    if (offer != null && (stage is ImportStage.Failed || stage is ImportStage.LimitWaiting || stage is ImportStage.TryingAgain)) {
        BackupModelCard(offer.name, offer.fromProfileName, actions.onAddBackup)
    }
    if (pick) ServicePicker(ai.services, job.attempts.lastOrNull()?.serviceId, onDismiss = { pick = false }) { actions.onRetryWith(job.id, it) }
    if (edit) {
        PasteTextDialog(
            title = stringResource(R.string.imports_edit_retry),
            label = stringResource(R.string.imports_edit_label),
            onDismiss = { edit = false },
            onSave = {
                edit = false
                actions.onEditAndRetry(job.id, it)
            },
            initial = job.draft?.userText ?: job.draft?.notes.orEmpty(),
            confirm = stringResource(R.string.imports_retry),
        )
    }
}

/** "Try with another AI service": one at a time, as Forkcast's radio list. */
@Composable
private fun ServicePicker(services: List<AiProfile>, lastId: String?, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var chosen by remember { mutableStateOf(services.firstOrNull { it.id != lastId }?.id) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.imports_try_other)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                services.forEach { p ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(selected = chosen == p.id, role = Role.RadioButton, onClick = { chosen = p.id }),
                    ) {
                        RadioButton(selected = chosen == p.id, onClick = null)
                        Text(p.name, modifier = Modifier.padding(start = 12.dp))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = chosen != null,
                onClick = {
                    chosen?.let(onPick)
                    onDismiss()
                },
            ) { Text(stringResource(R.string.imports_retry)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** What can be done about [problem], as full-width buttons with the likeliest first. */
@Composable
private fun Fixes(job: ImportJob, problem: ImportProblem, actions: ImportActions, onPaste: () -> Unit, onOpen: () -> Unit, onSearch: () -> Unit) {
    when (problem) {
        ImportProblem.CAPTION_HIDDEN -> {
            Wide(R.string.imports_paste_caption, primary = true, onClick = onPaste)
            Wide(R.string.imports_open_post, onClick = onOpen)
        }
        ImportProblem.POST_HAS_NO_RECIPE -> {
            // A post with no words of its own gives a search nothing to go on.
            val searchable = job.draft?.searchQuery != null || job.draft?.title != null || job.draft?.author != null
            if (searchable) {
                Wide(R.string.imports_find_full_recipe, primary = true) {
                    onSearch()
                    actions.onFindFullRecipe(job.id)
                }
            }
            Wide(R.string.imports_paste_recipe, primary = !searchable, onClick = onPaste)
            Wide(R.string.imports_use_whats_there) { actions.onUseWhatsThere(job.id) }
        }
        ImportProblem.UNREACHABLE, ImportProblem.REFUSED, ImportProblem.STOPPED -> {
            Wide(R.string.imports_retry, primary = true) { actions.onRetry(job.id) }
            Wide(R.string.imports_paste_recipe, onClick = onPaste)
            Wide(R.string.imports_open_page, onClick = onOpen)
        }
        ImportProblem.NO_RECIPE, ImportProblem.NOT_A_PAGE -> {
            Wide(R.string.imports_paste_recipe, primary = true, onClick = onPaste)
            Wide(R.string.imports_open_page, onClick = onOpen)
        }
        ImportProblem.AI_NEEDS_PERMISSION -> {
            Wide(R.string.imports_allow, primary = true) { actions.onAllow(job.id) }
            if (job.canReviewWithoutAi) {
                Wide(R.string.imports_review_without_ai) { actions.onReviewWithoutAi(job.id) }
            } else {
                Wide(R.string.imports_paste_recipe, onClick = onPaste)
            }
        }
        // With an AI step these are AiFixes'; without one there's nothing left to ask, so Retry.
        ImportProblem.AI_FAILED -> Wide(R.string.imports_retry, primary = true) { actions.onRetry(job.id) }
    }
}

@Composable
private fun Wide(@StringRes label: Int, primary: Boolean = false, onClick: () -> Unit) {
    val modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    if (primary) {
        Button(onClick = onClick, modifier = modifier) { Text(stringResource(label)) }
    } else {
        // The card's text color: the outline's default is too faint on the error container.
        OutlinedButton(onClick = onClick, colors = ButtonDefaults.outlinedButtonColors(contentColor = LocalContentColor.current), modifier = modifier) {
            Text(stringResource(label))
        }
    }
}

/** "Details" for troubleshooting: the link, and every AI request with time, service, model, duration and result. */
@Composable
private fun Details(job: ImportJob) {
    val res = LocalResources.current
    val clock = clockFormatter(seconds = true)
    val small = MaterialTheme.typography.bodySmall
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(res.getString(R.string.details_link, job.input), style = small, maxLines = DETAIL_LINES, overflow = TextOverflow.Ellipsis)
        if (job.attempts.isNotEmpty()) {
            Text(stringResource(R.string.details_requests), style = MaterialTheme.typography.labelLarge)
            job.attempts.asReversed().forEach { a ->
                Column {
                    Text(res.getString(R.string.details_request_line, clock.formatEpoch(a.atMs), a.serviceName, a.model, elapsed(a.durationMs), a.result), style = small)
                    val extra = listOfNotNull(
                        a.httpStatus?.let { "HTTP $it" },
                        a.providerCode,
                        a.quota,
                        a.retryAfterMs?.let { res.getString(R.string.details_retry_after, elapsed(it)) },
                    )
                    if (extra.isNotEmpty()) Text(extra.joinToString(SEPARATOR), style = small)
                    a.message?.takeIf { !a.ok }?.let { Text(it, style = small) }
                }
            }
        }
    }
}

private class CardWords(@param:DrawableRes val icon: Int, val headline: String, val body: String?)

@Composable
private fun words(stage: ImportStage, job: ImportJob, now: Long): CardWords {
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

private const val TICK_MS = 1_000L
private const val HALF = 0.5f
private const val DETAIL_LINES = 6
private const val SERVER_ERROR = 500
private const val BAD_REQUEST = 400
private const val MS_PER_SECOND = 1000
private const val SECONDS_PER_MINUTE = 60
private const val BULLET = "• "
private const val SEPARATOR = " · "
private val CORNER = 20.dp
private const val PERCENT_ROUND = 50
