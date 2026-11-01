package app.forkbook.ui.imports

import android.content.ClipboardManager
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.forkbook.R
import app.forkbook.core.data.imports.ImportDiscards
import app.forkbook.core.data.imports.ImportRepository
import app.forkbook.core.model.ImportJob
import app.forkbook.core.model.ImportProblem
import app.forkbook.ui.common.AppearIn
import app.forkbook.ui.format.clockFormatter
import app.forkbook.ui.format.formatEpoch
import app.forkbook.ui.help.HelpLink
import app.forkbook.ui.settings.SettingsScaffold
import app.forkbook.ui.theme.Motion
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.net.URLEncoder
import javax.inject.Inject

@HiltViewModel
class ImportsViewModel @Inject constructor(private val imports: ImportRepository, private val discards: ImportDiscards) : ViewModel() {
    val jobs: StateFlow<List<ImportJob>?> = imports.jobs.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    private val undo = MutableStateFlow<ImportJob?>(null)

    /** An entry just discarded, while its Undo is offered. */
    val pendingUndo: StateFlow<ImportJob?> = undo.asStateFlow()

    fun retry(id: String) = viewModelScope.launch { imports.retry(id) }

    /** Off the page now, with Undo. A second discard ends the first one's Undo. */
    fun discard(id: String) = viewModelScope.launch {
        undo.value?.let { discards.forget(it.id) }
        undo.value = discards.discard(id)
    }

    fun undoDiscard() = viewModelScope.launch {
        val job = undo.value ?: return@launch
        undo.value = null
        discards.restore(job)
    }

    /** The Undo snackbar went away without Undo. */
    fun undoExpired() = viewModelScope.launch {
        val job = undo.value ?: return@launch
        undo.value = null
        discards.forget(job.id)
    }

    fun provideText(id: String, text: String) = viewModelScope.launch { imports.provideText(id, text) }

    fun useWhatsThere(id: String) = viewModelScope.launch { imports.useWhatsThere(id) }

    fun findingFullRecipe(id: String) = viewModelScope.launch { imports.findingFullRecipe(id) }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

/** What a card's buttons do. */
data class ImportActions(
    val onReview: (String) -> Unit = {},
    val onRetry: (String) -> Unit = {},
    val onDiscard: (String) -> Unit = {},
    val onProvideText: (String, String) -> Unit = { _, _ -> },
    val onUseWhatsThere: (String) -> Unit = {},
    val onFindFullRecipe: (String) -> Unit = {},
)

/** What review left for this page to say or do: "Saved to your Library", or a discard to offer Undo for. */
data class ReviewResult(
    val saved: Boolean = false,
    val onSavedShown: () -> Unit = {},
    val discard: String? = null,
    val onDiscardHandled: () -> Unit = {},
)

@Composable
fun ImportsRoute(onBack: () -> Unit, onReview: (String) -> Unit, result: ReviewResult = ReviewResult(), viewModel: ImportsViewModel = hiltViewModel()) {
    val jobs by viewModel.jobs.collectAsStateWithLifecycle()
    val undo by viewModel.pendingUndo.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(result.saved) {
        if (!result.saved) return@LaunchedEffect
        result.onSavedShown()
        // Not in this effect: clearing the flag ends it, and the snackbar with it.
        scope.launch { snackbar.showSnackbar(resources.getString(R.string.review_saved)) }
    }
    LaunchedEffect(result.discard) {
        result.discard?.let {
            viewModel.discard(it)
            result.onDiscardHandled()
        }
    }
    // Same as a Library delete: the snackbar stays a few seconds, then the discard is final.
    LaunchedEffect(undo?.id) {
        if (undo == null) return@LaunchedEffect
        val shown = snackbar.showSnackbar(
            message = resources.getString(R.string.imports_discarded),
            actionLabel = resources.getString(R.string.action_undo),
            duration = SnackbarDuration.Long,
        )
        if (shown == SnackbarResult.ActionPerformed) viewModel.undoDiscard() else viewModel.undoExpired()
    }
    ImportsScreen(
        jobs = jobs,
        onBack = onBack,
        snackbar = snackbar,
        actions = ImportActions(
            onReview = onReview,
            onRetry = { viewModel.retry(it) },
            onDiscard = { viewModel.discard(it) },
            onProvideText = { id, text -> viewModel.provideText(id, text) },
            onUseWhatsThere = { viewModel.useWhatsThere(it) },
            onFindFullRecipe = { viewModel.findingFullRecipe(it) },
        ),
    )
}

/** The Imports queue (IMP-1): one status card per entry, Forkcast's way (planning/DESIGN.md §9). */
@Composable
fun ImportsScreen(jobs: List<ImportJob>?, onBack: () -> Unit, actions: ImportActions, snackbar: SnackbarHostState? = null) {
    SettingsScaffold(title = stringResource(R.string.imports_title), onBack = onBack, snackbarHostState = snackbar) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).animateContentSize(Motion.change()),
        ) {
            if (jobs?.isEmpty() == true) {
                Text(stringResource(R.string.imports_empty), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // Cards here when the page opened just show; one added later, or brought back by Undo, fades and rises in.
            val shownAtStart = remember(jobs == null) { jobs?.mapTo(HashSet()) { it.id }.orEmpty() }
            jobs?.forEach { job -> key(job.id) { AppearIn(job.id !in shownAtStart) { ImportCard(job, actions) } } }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ImportCard(job: ImportJob, actions: ImportActions) {
    val stage = ImportStage.of(job)
    val colors = MaterialTheme.colorScheme
    val failed = stage is ImportStage.Failed
    val container = if (failed) colors.errorContainer else colors.surfaceContainerLow
    val content = if (failed) colors.onErrorContainer else colors.onSurface
    val words = words(stage, job)
    var paste by rememberSaveable { mutableStateOf(false) }
    val uri = LocalUriHandler.current
    CompositionLocalProvider(LocalContentColor provides content) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().background(container, RoundedCornerShape(CORNER)).padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(painterResource(words.icon), contentDescription = null)
                Text(words.headline, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).semantics { heading() })
            }
            Text(words.body, style = MaterialTheme.typography.bodyMedium)
            if (stage == ImportStage.Working) LinearProgressIndicator(Modifier.fillMaxWidth())
            val problem = (stage as? ImportStage.Failed)?.problem ?: (stage as? ImportStage.NeedsText)?.problem
            if (stage == ImportStage.Ready) Wide(R.string.imports_review, primary = true) { actions.onReview(job.id) }
            problem?.let {
                Fixes(job, it, actions, onPaste = { paste = true }, onOpen = { uri.openUri(job.input) }, onSearch = { uri.openUri(fullRecipeSearch(job)) })
            }
            var details by rememberSaveable { mutableStateOf(false) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { details = !details }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.imports_details), color = content)
                }
                problem?.let { HelpLink(it.help(), color = content) }
                TextButton(onClick = { actions.onDiscard(job.id) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.imports_discard), color = content)
                }
            }
            // The link or the start of the text, for troubleshooting.
            if (details) Text(job.input, style = MaterialTheme.typography.bodySmall, maxLines = DETAIL_LINES, overflow = TextOverflow.Ellipsis)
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
            val searchable = job.draft?.title != null || job.draft?.author != null
            if (searchable) {
                Wide(R.string.imports_find_full_recipe, primary = true) {
                    onSearch()
                    actions.onFindFullRecipe(job.id)
                }
            }
            Wide(R.string.imports_paste_recipe, primary = !searchable, onClick = onPaste)
            Wide(R.string.imports_use_whats_there) { actions.onUseWhatsThere(job.id) }
        }
        ImportProblem.UNREACHABLE, ImportProblem.REFUSED -> {
            Wide(R.string.imports_retry, primary = true) { actions.onRetry(job.id) }
            Wide(R.string.imports_paste_recipe, onClick = onPaste)
            Wide(R.string.imports_open_page, onClick = onOpen)
        }
        ImportProblem.NO_RECIPE, ImportProblem.NOT_A_PAGE -> {
            Wide(R.string.imports_paste_recipe, primary = true, onClick = onPaste)
            Wide(R.string.imports_open_page, onClick = onOpen)
        }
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

private class CardWords(@param:DrawableRes val icon: Int, val headline: String, val body: String)

@Composable
private fun words(stage: ImportStage, job: ImportJob): CardWords = when (stage) {
    ImportStage.Working -> CardWords(R.drawable.ic_schedule, stringResource(R.string.imports_working), stringResource(R.string.imports_working_body))
    ImportStage.WaitingForConnection -> CardWords(R.drawable.ic_schedule, stringResource(R.string.imports_offline), stringResource(R.string.imports_offline_body))
    is ImportStage.TryingAgain -> CardWords(
        R.drawable.ic_schedule,
        stringResource(R.string.imports_trying_again),
        stringResource(R.string.imports_trying_again_body, stage.attempt, stage.maxAttempts, clockFormatter().formatEpoch(stage.nextAtMs)),
    )
    ImportStage.Ready -> CardWords(
        R.drawable.ic_check_circle,
        job.draft?.title ?: stringResource(R.string.imports_ready_untitled),
        stringResource(R.string.imports_ready_body),
    )
    is ImportStage.NeedsText, is ImportStage.Failed -> {
        val problem = (stage as? ImportStage.Failed)?.problem ?: (stage as ImportStage.NeedsText).problem
        val (headline, body) = when (problem) {
            ImportProblem.UNREACHABLE -> R.string.imports_unreachable to R.string.imports_unreachable_body
            ImportProblem.REFUSED -> R.string.imports_refused to R.string.imports_refused_body
            ImportProblem.NOT_A_PAGE -> R.string.imports_not_a_page to R.string.imports_not_a_page_body
            ImportProblem.NO_RECIPE -> R.string.imports_no_recipe to R.string.imports_no_recipe_body
            ImportProblem.CAPTION_HIDDEN -> R.string.imports_caption_hidden to R.string.imports_caption_hidden_body
            ImportProblem.POST_HAS_NO_RECIPE -> R.string.imports_post_no_recipe to R.string.imports_post_no_recipe_body
        }
        CardWords(R.drawable.ic_notifications, stringResource(headline), stringResource(body))
    }
}

/** A search for the recipe behind a post (IMP-7). AI will write a better query in Phase 5; this is the post's own words. */
internal fun fullRecipeSearch(job: ImportJob): String {
    val words = listOfNotNull(job.draft?.title, job.draft?.author, RECIPE_WORD).joinToString(" ")
    return ImportLinks.SEARCH + URLEncoder.encode(words, "UTF-8")
}

private const val RECIPE_WORD = "recipe"
private const val DETAIL_LINES = 6
private val CORNER = 20.dp

/** One place for outside addresses (CLAUDE.md, "the same goes for guide URLs"). */
internal object ImportLinks {
    const val SEARCH = "https://www.google.com/search?q="
}

/** A long piece of text, with a Paste button for the clipboard (IMP-2, IMP-5). */
@Composable
fun PasteTextDialog(title: String, label: String, onDismiss: () -> Unit, onSave: (String) -> Unit, singleLine: Boolean = false, initial: String = "") {
    val context = LocalContext.current
    var text by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(label) },
                    singleLine = singleLine,
                    minLines = if (singleLine) 1 else TEXT_LINES,
                    keyboardOptions = KeyboardOptions(capitalization = if (singleLine) KeyboardCapitalization.None else KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    onClick = {
                        val clip = context.getSystemService(ClipboardManager::class.java)?.primaryClip
                        clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.let { text = it.toString() }
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.imports_paste)) }
            }
        },
        confirmButton = {
            TextButton(enabled = text.isNotBlank(), onClick = { onSave(text) }) { Text(stringResource(R.string.imports_import)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private const val TEXT_LINES = 6
