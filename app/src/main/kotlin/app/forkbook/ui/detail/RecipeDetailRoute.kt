package app.forkbook.ui.detail

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalResources
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.R
import app.forkbook.ui.format.Formats
import app.forkbook.ui.nutrition.PickerActions
import kotlinx.coroutines.launch

/** One recipe, as a page on phones and as the detail pane on wide windows. [onBack] is null beside the list. */
@Composable
fun RecipeDetailRoute(id: String, onBack: (() -> Unit)?, onEdit: () -> Unit, onDelete: () -> Unit, onOpen: (String) -> Unit, onStartCooking: (Double) -> Unit) {
    val viewModel = hiltViewModel<RecipeDetailViewModel, RecipeDetailViewModel.Factory>(key = id) { it.create(id) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    // The slider's number goes with the page, so it survives process death too (PageServings says why it's kept here).
    var savedServings by rememberSaveable(id) { mutableStateOf<Double?>(null) }
    LaunchedEffect(viewModel) { savedServings?.let(viewModel.servings::set) }
    val resources = LocalResources.current
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is DetailEvent.Duplicated -> onOpen(event.id)
                is DetailEvent.Unfavorited -> launch {
                    val result = snackbar.showSnackbar(
                        message = resources.getString(R.string.favorite_removed, event.title),
                        actionLabel = resources.getString(R.string.action_undo),
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) viewModel.toggleFavorite()
                }
                is DetailEvent.DefaultServingsSaved -> launch {
                    val servings = resources.getQuantityString(
                        R.plurals.recipe_servings,
                        Formats.pluralCount(event.servings),
                        Formats.number(event.servings, resources.configuration.locales[0]),
                    )
                    snackbar.showSnackbar(resources.getString(R.string.servings_default_saved, servings))
                }
            }
        }
    }
    RecipeDetailScreen(
        state = state,
        snackbar = snackbar,
        actions = DetailActions(
            onBack = onBack,
            onEdit = onEdit,
            onStartCooking = { onStartCooking(state.servings) },
            onToggleFavorite = viewModel::toggleFavorite,
            onDuplicate = { viewModel.duplicate { title -> resources.getString(R.string.recipe_copy_title, title) } },
            onDelete = onDelete,
            onBasis = viewModel::setBasis,
            onServings = {
                viewModel.servings.set(it)
                savedServings = it
            },
            onSaveDefaultServings = { viewModel.servings.saveDefault() },
            onChooseFood = { viewModel.openPicker(it) },
            picker = PickerActions(
                onQuery = viewModel::setQuery,
                onSearchOnline = { viewModel.searchOnline() },
                onChoose = { viewModel.choose(it) },
                onGrams = { viewModel.setGrams(it) },
                onDismiss = viewModel::closePicker,
            ),
        ),
    )
}
