package app.forkbook.ui.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.layout.PaneAdaptedValue
import androidx.compose.material3.adaptive.navigation.NavigableListDetailPaneScaffold
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.R
import app.forkbook.ui.detail.DetailActions
import app.forkbook.ui.detail.DetailEvent
import app.forkbook.ui.detail.RecipeDetailScreen
import app.forkbook.ui.detail.RecipeDetailViewModel
import app.forkbook.ui.nutrition.PickerActions
import kotlinx.coroutines.launch

/**
 * The Library with recipe detail: list then detail on phones, side by side where there's room (NAV-3).
 * [openRequest] opens a recipe the editor just saved.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun LibraryRoute(
    openRequest: String?,
    onOpenHandled: () -> Unit,
    onCreate: () -> Unit,
    onEdit: (String) -> Unit,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navigator = rememberListDetailPaneScaffoldNavigator<String>()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val selectedId = navigator.currentDestination?.contentKey
    val twoPane = navigator.scaffoldValue[ListDetailPaneScaffoldRole.List] == PaneAdaptedValue.Expanded &&
        navigator.scaffoldValue[ListDetailPaneScaffoldRole.Detail] == PaneAdaptedValue.Expanded

    fun open(id: String) = scope.launch { navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, id) }

    LaunchedEffect(openRequest) {
        if (openRequest != null) {
            navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, openRequest)
            onOpenHandled()
        }
    }

    // Undo for a delete (LIB-2): the snackbar stays a few seconds, then the delete is final.
    val pending = state.pendingUndo
    LaunchedEffect(pending?.id) {
        if (pending == null) return@LaunchedEffect
        val result = snackbar.showSnackbar(
            message = resources.getString(R.string.library_deleted, pending.title),
            actionLabel = resources.getString(R.string.action_undo),
            withDismissAction = true,
            duration = SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) viewModel.undoDelete() else viewModel.undoExpired()
    }

    NavigableListDetailPaneScaffold(
        navigator = navigator,
        listPane = {
            AnimatedPane {
                LibraryScreen(
                    state = state,
                    actions = LibraryActions(
                        onText = viewModel::setText,
                        onFilters = viewModel::setFilters,
                        onClear = viewModel::clearSearchAndFilters,
                        onSort = viewModel::setSort,
                        onToggleLayout = viewModel::toggleLayout,
                        onOpen = { open(it) },
                        onCreate = onCreate,
                    ),
                    snackbar = snackbar,
                    selectedId = if (twoPane) selectedId else null,
                )
            }
        },
        detailPane = {
            AnimatedPane {
                val id = selectedId
                if (id == null) {
                    NothingSelected()
                } else {
                    DetailPane(
                        id = id,
                        onBack = if (twoPane) null else ({ scope.launch { navigator.navigateBack() } }),
                        onEdit = { onEdit(id) },
                        onDelete = {
                            viewModel.delete(id)
                            scope.launch { navigator.navigateBack() }
                        },
                        onOpen = { open(it) },
                    )
                }
            }
        },
    )
}

@Composable
private fun DetailPane(id: String, onBack: (() -> Unit)?, onEdit: () -> Unit, onDelete: () -> Unit, onOpen: (String) -> Unit) {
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

@Composable
private fun NothingSelected() {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(
            stringResource(R.string.library_pick_recipe),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
