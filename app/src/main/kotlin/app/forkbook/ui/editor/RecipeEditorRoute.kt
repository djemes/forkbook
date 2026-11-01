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
import androidx.compose.ui.platform.LocalResources
import androidx.core.content.FileProvider
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.R
import app.forkbook.core.data.recipe.newRecipeId
import kotlinx.coroutines.launch
import java.io.File

/**
 * The editor with its system pickers: the Photo Picker for the gallery and the system camera app for a new
 * photo, so Forkbook needs no storage or camera permission (LIB-6).
 */
@Composable
fun RecipeEditorRoute(onSaved: (String) -> Unit, onClose: () -> Unit, viewModel: RecipeEditorViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val locale = LocalConfiguration.current.locales[0]
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var askDiscard by rememberSaveable { mutableStateOf(false) }
    var captureFile by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { viewModel.load(locale) }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is EditorEvent.Saved -> onSaved(event.id)
                EditorEvent.Closed -> onClose()
                EditorEvent.CoverFailed -> snackbar.showSnackbar(resources.getString(R.string.editor_photo_failed))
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
            onSave = { viewModel.save(locale) },
            onClose = ::close,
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
                    scope.launch { snackbar.showSnackbar(resources.getString(R.string.editor_photo_no_camera)) }
                }
            },
            onRemovePhoto = viewModel::removeCover,
        ),
        snackbar = snackbar,
        askDiscard = askDiscard,
        onDismissDiscard = { askDiscard = false },
        onConfirmDiscard = {
            askDiscard = false
            viewModel.discard()
        },
    )
}
