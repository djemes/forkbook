package app.forkbook.ui.imports

import android.net.Uri
import android.content.ClipboardManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.res.painterResource
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.forkbook.R
import app.forkbook.core.data.ai.AiRepository
import app.forkbook.core.data.imports.ImportDiscards
import app.forkbook.core.data.imports.PictureDownloads
import app.forkbook.core.data.imports.ImportRepository
import app.forkbook.core.data.settings.ConsentRepository
import app.forkbook.core.model.ImportJob
import app.forkbook.ui.ai.AiConsentSheet
import app.forkbook.ui.common.AppearIn
import app.forkbook.ui.recipefile.AddedSnackbar
import app.forkbook.ui.recipefile.OpenFileNav
import app.forkbook.ui.recipefile.RecipeFileOpenViewModel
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
class ImportsViewModel @Inject constructor(
    private val imports: ImportRepository,
    private val discards: ImportDiscards,
    private val downloads: PictureDownloads,
    ai: AiRepository,
    consent: ConsentRepository,
) : ViewModel() {
    val jobs: StateFlow<List<ImportJob>?> = imports.jobs.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    /** The card's AI actions, shared with the review. */
    val ai = ImportAiActions(ai, consent, imports, viewModelScope)

    /** The services to pick from, and the one-tap backup. */
    val aiState: StateFlow<ImportAiState> = this.ai.state.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ImportAiState())

    private val undo = MutableStateFlow<ImportJob?>(null)

    /** An entry just discarded, while its Undo is offered. */
    val pendingUndo: StateFlow<ImportJob?> = undo.asStateFlow()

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

    private val photoFailed = MutableStateFlow(false)

    /** "Add photo" picked one that couldn't be read: the page says so once. */
    val addPhotoFailed: StateFlow<Boolean> = photoFailed.asStateFlow()

    fun addPhoto(id: String, index: Int, uri: Uri) = viewModelScope.launch {
        if (!downloads.addPhoto(id, index, uri)) photoFailed.value = true
    }

    fun addPhotoFailedShown() {
        photoFailed.value = false
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

/**
 * What review left for this page to say or do: "Saved to your Library", or a discard to offer Undo for. [added]: what a
 * file's checklist brought in when some of it waits here for review (Phase 8.8), as [app.forkbook.ui.recipefile.AddedSnackbar] takes it.
 */
data class ReviewResult(
    val saved: Boolean = false,
    val onSavedShown: () -> Unit = {},
    val discard: String? = null,
    val onDiscardHandled: () -> Unit = {},
    val added: String? = null,
    val onAddedHandled: () -> Unit = {},
)

@Composable
@Suppress("LongParameterList") // Where the page can go, and what review left for it.
fun ImportsRoute(
    onBack: () -> Unit,
    onReview: (String) -> Unit,
    onChooseRecipes: (String) -> Unit,
    result: ReviewResult = ReviewResult(),
    /** A recipe file's checklist (IMP-14). */
    onRecipeFile: (String) -> Unit = {},
    viewModel: ImportsViewModel = hiltViewModel(),
    fileOpener: RecipeFileOpenViewModel = hiltViewModel(),
) {
    val jobs by viewModel.jobs.collectAsStateWithLifecycle()
    val undo by viewModel.pendingUndo.collectAsStateWithLifecycle()
    val ai by viewModel.aiState.collectAsStateWithLifecycle()
    val consentAsk by viewModel.ai.consent.ask.collectAsStateWithLifecycle()
    val photoFailed by viewModel.addPhotoFailed.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(photoFailed) {
        if (!photoFailed) return@LaunchedEffect
        viewModel.addPhotoFailedShown()
        scope.launch { snackbar.showSnackbar(resources.getString(R.string.imports_add_photo_unreadable)) }
    }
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
    AddedSnackbar(result.added, result.onAddedHandled, snackbar)
    // Open a file (IMP-14): every file opens the checklist.
    val resolver = LocalContext.current.applicationContext.contentResolver
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        fileOpener.open(
            read = { resolver.openInputStream(uri) },
            nav = OpenFileNav(
                onRecipeFile = onRecipeFile,
                onFailed = { scope.launch { snackbar.showSnackbar(resources.getString(R.string.recipe_file_unreadable)) } },
            ),
        )
    }
    ImportsScreen(
        jobs = jobs,
        onBack = onBack,
        onOpenFile = { pickFile.launch(arrayOf("*/*")) },
        snackbar = snackbar,
        ai = ai,
        actions = viewModel.ai.actions(
            ImportActions(
                onReview = onReview,
                onDiscard = { viewModel.discard(it) },
                onProvideText = { id, text -> viewModel.provideText(id, text) },
                onUseWhatsThere = { viewModel.useWhatsThere(it) },
                onFindFullRecipe = { viewModel.findingFullRecipe(it) },
                onChooseRecipes = onChooseRecipes,
                onAddPhoto = { id, index, uri -> viewModel.addPhoto(id, index, uri) },
            ),
        ),
    )
    consentAsk?.let { ask ->
        AiConsentSheet(ask.profile.provider, ask.profile.baseUrl, onAllow = { viewModel.ai.consent.allow() }, onNotNow = { viewModel.ai.consent.dismiss() })
    }
}

/** The Imports queue (IMP-1): one status card per entry, Forkcast's way (planning/DESIGN.md §9). */
@Composable
fun ImportsScreen(
    jobs: List<ImportJob>?,
    onBack: () -> Unit,
    actions: ImportActions,
    snackbar: SnackbarHostState? = null,
    ai: ImportAiState = ImportAiState(),
    onOpenFile: () -> Unit = {},
) {
    SettingsScaffold(
        title = stringResource(R.string.imports_title),
        onBack = onBack,
        snackbarHostState = snackbar,
        actions = {
            IconButton(onClick = onOpenFile) { Icon(painterResource(R.drawable.ic_file_open), stringResource(R.string.add_open_file)) }
        },
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).animateContentSize(Motion.change()),
        ) {
            if (jobs?.isEmpty() == true) {
                Text(stringResource(R.string.imports_empty), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // Cards here when the page opened just show; one added later, or brought back by Undo, fades and rises in.
            val shownAtStart = remember(jobs == null) { jobs?.mapTo(HashSet()) { it.id }.orEmpty() }
            // A cookbook's recipes follow its card, in the book's order (IMP-8).
            val ids = jobs?.mapTo(HashSet()) { it.id }.orEmpty()
            val children = jobs.orEmpty().filter { it.parentJobId in ids }.groupBy { it.parentJobId }
            jobs.orEmpty().filter { it.parentJobId !in ids }.forEach { job ->
                val own = children[job.id].orEmpty().sortedBy { it.createdAt }
                key(job.id) { AppearIn(job.id !in shownAtStart) { ImportCard(job, actions, ai, book = BookProgress.of(own)) } }
                own.forEach { child -> key(child.id) { AppearIn(child.id !in shownAtStart) { ImportCard(child, actions, ai) } } }
            }
        }
    }
}

/** A search for the recipe behind a post (IMP-7): the AI's query when it wrote one, else the post's own words. */
internal fun fullRecipeSearch(job: ImportJob): String {
    val words = job.draft?.searchQuery ?: listOfNotNull(job.draft?.title, job.draft?.author, RECIPE_WORD).joinToString(" ")
    return ImportLinks.SEARCH + URLEncoder.encode(words, "UTF-8")
}

private const val RECIPE_WORD = "recipe"

/** One place for outside addresses (CLAUDE.md, "the same goes for guide URLs"). */
object ImportLinks {
    const val SEARCH = "https://www.google.com/search?q="
}

/** A long piece of text, with a Paste button for the clipboard (IMP-2, IMP-5). */
@Composable
@Suppress("LongParameterList") // A dialog's words and its two outcomes.
fun PasteTextDialog(
    title: String,
    label: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    singleLine: Boolean = false,
    initial: String = "",
    confirm: String? = null,
) {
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
            TextButton(enabled = text.isNotBlank(), onClick = { onSave(text) }) { Text(confirm ?: stringResource(R.string.imports_import)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private const val TEXT_LINES = 6
