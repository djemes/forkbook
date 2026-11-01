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
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.R
import app.forkbook.ui.detail.RecipeDetailRoute
import app.forkbook.ui.imports.AddActions
import app.forkbook.ui.imports.AddSheet
import app.forkbook.ui.imports.PasteTextDialog

/** Where the Library can go, and what the rest of the app asks of it. */
data class HomeNav(
    val openRecipe: (String) -> Unit = {},
    val newRecipe: () -> Unit = {},
    val imports: () -> Unit = {},
    val editRecipe: (String) -> Unit = {},
    val startCooking: (String) -> Unit = {},
    val shopping: () -> Unit = {},
    val settings: () -> Unit = {},
    /** A recipe to show: the editor just saved it, or the window just got wide. */
    val openRequest: String? = null,
    val onOpenHandled: () -> Unit = {},
    /** A recipe deleted on its own page: deleted here, so Undo shows on the Library. */
    val deleteRequest: String? = null,
    val onDeleteHandled: () -> Unit = {},
)

/** Where the Add button has got to. */
private enum class AddStep { SHEET, LINK, TEXT }

/** From 840 dp wide the window holds the list and a recipe side by side (NAV-3). */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun showsTwoPanes(): Boolean = calculatePaneScaffoldDirective(currentWindowAdaptiveInfo()).maxHorizontalPartitions > 1

/**
 * The home screen. On phones a recipe is a page of its own, so it moves like every other page (planning/DESIGN.md
 * §15); on wide windows it opens beside the list. The selection survives the window narrowing, and then becomes that page.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun LibraryRoute(nav: HomeNav, viewModel: LibraryViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Only for the pane layout: the open recipe is `selected`, and Back is the NavHost's.
    val navigator = rememberListDetailPaneScaffoldNavigator<String>()
    val twoPanes = showsTwoPanes()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf<AddStep?>(null) }

    when (adding) {
        AddStep.SHEET -> AddSheet(
            importCount = state.importCount,
            actions = AddActions(
                onLink = { adding = AddStep.LINK },
                onWrite = {
                    adding = null
                    nav.newRecipe()
                },
                onPasteText = { adding = AddStep.TEXT },
                onImports = {
                    adding = null
                    nav.imports()
                },
            ),
            onDismiss = { adding = null },
        )
        AddStep.LINK, AddStep.TEXT -> {
            val link = adding == AddStep.LINK
            PasteTextDialog(
                title = stringResource(if (link) R.string.add_link else R.string.add_paste_text),
                label = stringResource(if (link) R.string.add_link_label else R.string.add_text_label),
                singleLine = link,
                onDismiss = { adding = null },
                onSave = { text ->
                    adding = null
                    viewModel.addImport(text)
                    nav.imports()
                },
            )
        }
        null -> Unit
    }

    LaunchedEffect(nav.openRequest) {
        nav.openRequest?.let {
            selected = it
            nav.onOpenHandled()
        }
    }
    LaunchedEffect(nav.deleteRequest) {
        nav.deleteRequest?.let {
            viewModel.delete(it)
            if (selected == it) selected = null
            nav.onDeleteHandled()
        }
    }
    LaunchedEffect(twoPanes, selected) {
        if (!twoPanes) {
            selected?.let {
                selected = null
                nav.openRecipe(it)
            }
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

    val actions = LibraryActions(
        onText = viewModel::setText,
        onFilters = viewModel::setFilters,
        onClear = viewModel::clearSearchAndFilters,
        onSort = viewModel::setSort,
        onToggleLayout = viewModel::toggleLayout,
        onOpen = { if (twoPanes) selected = it else nav.openRecipe(it) },
        onCreate = { adding = AddStep.SHEET },
        onImports = nav.imports,
        onShopping = nav.shopping,
        onSettings = nav.settings,
    )
    if (!twoPanes) {
        LibraryScreen(state = state, actions = actions, snackbar = snackbar)
        return
    }
    ListDetailPaneScaffold(
        directive = navigator.scaffoldDirective,
        value = navigator.scaffoldValue,
        listPane = { AnimatedPane { LibraryScreen(state = state, actions = actions, snackbar = snackbar, selectedId = selected) } },
        detailPane = {
            AnimatedPane {
                val id = selected
                if (id == null) {
                    NothingSelected()
                } else {
                    RecipeDetailRoute(
                        id = id,
                        onBack = null,
                        onEdit = { nav.editRecipe(id) },
                        onDelete = {
                            viewModel.delete(id)
                            selected = null
                        },
                        onOpen = { selected = it },
                        onStartCooking = { nav.startCooking(id) },
                    )
                }
            }
        },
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
