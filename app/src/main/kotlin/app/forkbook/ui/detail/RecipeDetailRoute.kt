package app.forkbook.ui.detail

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalResources
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.R
import app.forkbook.ui.nutrition.PickerActions

/** One recipe, as a page on phones and as the detail pane on wide windows. [onBack] is null beside the list. */
@Composable
fun RecipeDetailRoute(id: String, onBack: (() -> Unit)?, onEdit: () -> Unit, onDelete: () -> Unit, onOpen: (String) -> Unit, onStartCooking: () -> Unit) {
    val viewModel = hiltViewModel<RecipeDetailViewModel, RecipeDetailViewModel.Factory>(key = id) { it.create(id) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is DetailEvent.Duplicated -> onOpen(event.id)
            }
        }
    }
    RecipeDetailScreen(
        state = state,
        actions = DetailActions(
            onBack = onBack,
            onEdit = onEdit,
            onStartCooking = onStartCooking,
            onToggleFavorite = viewModel::toggleFavorite,
            onDuplicate = { viewModel.duplicate { title -> resources.getString(R.string.recipe_copy_title, title) } },
            onDelete = onDelete,
            onBasis = viewModel::setBasis,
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
