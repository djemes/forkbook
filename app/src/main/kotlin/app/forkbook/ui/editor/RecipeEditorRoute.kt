package app.forkbook.ui.editor

import android.content.ActivityNotFoundException
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.core.content.FileProvider
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.R
import app.forkbook.core.data.recipe.newRecipeId
import app.forkbook.core.model.PdfPictureRef
import app.forkbook.ui.ai.AiConsentSheet
import app.forkbook.ui.help.HelpEntry
import app.forkbook.ui.help.LocalHelp
import app.forkbook.ui.help.showError
import app.forkbook.core.data.imports.FoundVideo
import app.forkbook.core.importer.VideoLinks
import app.forkbook.ui.video.rememberVideoUi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

/** Review's From the PDF (Phase 8.11): [onOpen] opens the picker, and [chosen] is the cover it came back with. */
data class PdfCoverNav(
    val onOpen: (PdfPictureRef) -> Unit = {},
    val chosen: String? = null,
    val onChosenHandled: () -> Unit = {},
)

/**
 * The editor with its system pickers: the Photo Picker for the gallery and the system camera app for a new
 * photo, so Forkbook needs no storage or camera permission (LIB-6).
 */
@Composable
fun RecipeEditorRoute(
    onSaved: (String) -> Unit,
    onClose: () -> Unit,
    onDelete: (String) -> Unit,
    onDiscardImport: (String) -> Unit = {},
    onOpenRecipe: (String) -> Unit = {},
    pdf: PdfCoverNav = PdfCoverNav(),
    viewModel: RecipeEditorViewModel = hiltViewModel(),
) {
    val page by viewModel.state.collectAsStateWithLifecycle()
    // The video's preview waits until the link has stopped changing, so a link being typed isn't looked up (Phase 8.15).
    var settledVideo by remember { mutableStateOf(page.form.video) }
    LaunchedEffect(page.form.video) {
        delay(VIDEO_SETTLE_MS)
        settledVideo = page.form.video
    }
    val state = page.copy(video = rememberVideoUi(settledVideo.takeIf { VideoLinks.parse(it)?.playsInApp == true }))
    val ai by viewModel.aiState.collectAsStateWithLifecycle()
    val consentAsk by viewModel.ai.consent.ask.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val locale = LocalConfiguration.current.locales[0]
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val openHelp = LocalHelp.current
    var askDiscard by rememberSaveable { mutableStateOf(false) }
    var captureFile by rememberSaveable { mutableStateOf<String?>(null) }

    val focus = LocalFocusManager.current

    // A focused field that disappears hands focus to the first one left, and on the Library that opens the keyboard.
    fun leaving(navigate: () -> Unit) {
        focus.clearFocus(force = true)
        navigate()
    }

    LaunchedEffect(Unit) { viewModel.load(locale) { resources.getString(R.string.review_found_from, it) } }
    LaunchedEffect(pdf.chosen) {
        pdf.chosen?.let { path ->
            viewModel.edit { it.copy(coverPath = path) }
            pdf.onChosenHandled()
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is EditorEvent.Saved -> leaving { onSaved(event.id) }
                EditorEvent.Closed -> leaving(onClose)
                is EditorEvent.ImportDiscarded -> leaving { onDiscardImport(event.jobId) }
                is EditorEvent.Deleted -> leaving { onDelete(event.id) }
                is EditorEvent.VideoNotFound -> launch {
                    val words = when (event.reason) {
                        FoundVideo.Offline -> R.string.editor_video_offline
                        FoundVideo.PageUnavailable -> R.string.editor_video_unavailable
                        else -> R.string.editor_video_none
                    }
                    snackbar.showError(resources.getString(words), resources.getString(R.string.help_link)) { openHelp(HelpEntry.RECIPE_VIDEO) }
                }
                EditorEvent.CoverFailed -> snackbar.showError(resources.getString(R.string.editor_photo_failed), resources.getString(R.string.help_link)) {
                    openHelp(HelpEntry.RECIPE_PHOTO)
                }
            }
        }
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { viewModel.setCover(it) } }
    val take = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val file = captureFile?.let(::File)
        captureFile = null
        if (taken && file != null) {
            viewModel.setCover(FileProvider.getUriForFile(context, "${context.packageName}.files", file), temporary = file)
        } else {
            file?.delete()
        }
    }

    fun close() = if (state.dirty) askDiscard = true else viewModel.discard()
    BackHandler(onBack = ::close)

    RecipeEditorScreen(
        state = state,
        actions = EditorActions(
            onEdit = viewModel::edit,
            onFindVideo = viewModel::findVideo,
            onSave = { viewModel.save(locale) },
            onClose = ::close,
            onDelete = viewModel::delete,
            newId = ::newRecipeId,
            onPickPhoto = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            onTakePhoto = {
                // Captures go to a private cache folder shared only with the camera app, then are re-encoded.
                val file = File(context.cacheDir, "camera").apply { mkdirs() }.let { File(it, "capture-${System.currentTimeMillis()}.jpg") }
                captureFile = file.path
                try {
                    take.launch(FileProvider.getUriForFile(context, "${context.packageName}.files", file))
                } catch (ignored: ActivityNotFoundException) {
                    captureFile = null
                    scope.launch {
                        snackbar.showError(resources.getString(R.string.editor_photo_no_camera), resources.getString(R.string.help_link)) {
                            openHelp(HelpEntry.RECIPE_PHOTO)
                        }
                    }
                }
            },
            onRemovePhoto = { viewModel.edit { it.copy(coverPath = null) } },
            onPdfPicture = { leaving { pdf.onOpen(it) } },
            onSaveDraft = { viewModel.endReview(locale, keep = true) },
            onDiscardImport = { viewModel.endReview(locale, keep = false) },
            onOpenDuplicate = { leaving { onOpenRecipe(it) } },
            onImportAnyway = viewModel::importAnyway,
            onCorrect = { viewModel.correct(it, locale) },
            onMakeServings = { viewModel.makeServings(it, locale) },
            onFit = { viewModel.fit(locale) },
            correction = viewModel.ai.actions(),
        ),
        ai = ai,
        snackbar = snackbar,
        askDiscard = askDiscard,
        onDismissDiscard = { askDiscard = false },
        onConfirmDiscard = {
            askDiscard = false
            viewModel.discard()
        },
    )
    consentAsk?.let { ask ->
        AiConsentSheet(ask.profile.provider, ask.profile.baseUrl, onAllow = { viewModel.ai.consent.allow() }, onNotNow = { viewModel.ai.consent.dismiss() })
    }
}

private const val VIDEO_SETTLE_MS = 600L
