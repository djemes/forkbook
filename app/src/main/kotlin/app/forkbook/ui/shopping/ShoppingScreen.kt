package app.forkbook.ui.shopping

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.R
import app.forkbook.core.domain.shopping.ShoppingRow
import app.forkbook.core.model.Aisle
import app.forkbook.core.model.ShoppingItem
import app.forkbook.core.model.ShoppingView
import app.forkbook.ui.shopping.export.ExportOptions
import app.forkbook.ui.shopping.export.ShoppingExportOutput
import app.forkbook.ui.shopping.export.ShoppingExportSheet
import app.forkbook.ui.shopping.export.ShoppingExportViewModel
import app.forkbook.ui.theme.Motion
import kotlinx.coroutines.launch
import java.util.Locale

/** What the shopping list can ask for. */
data class ShoppingActions(
    val onBack: () -> Unit = {},
    val onCheck: (ShoppingRow, Boolean) -> Unit = { _, _ -> },
    val onAdd: (String) -> Unit = {},
    val onEdit: (String, String) -> Unit = { _, _ -> },
    val onDelete: (ShoppingRow) -> Unit = {},
    val onToggleSelected: (String) -> Unit = {},
    val onClearSelection: () -> Unit = {},
    val onDeleteSelected: () -> Unit = {},
    val onMergeSelected: () -> Unit = {},
    val onSplitSelected: () -> Unit = {},
    val onClearChecked: () -> Unit = {},
    /** After the confirmation. */
    val onClearAll: () -> Unit = {},
    /** By aisle or A to Z. */
    val onView: (ShoppingView) -> Unit = {},
    /** "Move to aisle" for everything selected; remembered for those foods. */
    val onMoveSelected: (Aisle) -> Unit = {},
    /** A recipe chip's ×: its key and title. */
    val onRemoveRecipe: (String, String) -> Unit = { _, _ -> },
    val onCartCollapsed: (Boolean) -> Unit = {},
    /** Settings › Cooking › Pantry staples, from "Probably have". */
    val onPantry: () -> Unit = {},
    /** ⋮ › Export…, once the sheet's Export is tapped. */
    val onExport: (ExportOptions) -> Unit = {},
)

@Composable
fun ShoppingRoute(
    onBack: () -> Unit,
    onPantry: () -> Unit = {},
    viewModel: ShoppingViewModel = hiltViewModel(),
    exporter: ShoppingExportViewModel = hiltViewModel(),
    plan: PlanNoticeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    BackHandler(enabled = state.isSelecting) { viewModel.clearSelection() }
    LaunchedEffect(viewModel) {
        viewModel.event.collect { event ->
            snackbar.currentSnackbarData?.dismiss()
            val locale = resources.configuration.locales[0]
            val (message, items) = when (event) {
                is ShoppingEvent.Moved -> resources.getString(R.string.shopping_moved, resources.getString(aisleName(event.aisle))) to null
                is ShoppingEvent.Merged -> resources.getString(R.string.shopping_merged, capitalized(event.name, locale)) to null
                is ShoppingEvent.Split -> resources.getString(R.string.shopping_split_done, capitalized(event.name, locale)) to null
                is ShoppingEvent.Cleared -> resources.getQuantityString(R.plurals.shopping_cleared, event.items.size, event.items.size) to event.items
                is ShoppingEvent.ClearedAll -> resources.getQuantityString(R.plurals.shopping_cleared_all, event.items.size, event.items.size) to event.items
                is ShoppingEvent.RecipeRemoved -> resources.getString(R.string.shopping_recipe_removed, event.title) to event.items
                is ShoppingEvent.Deleted -> (
                    event.name?.let { resources.getString(R.string.shopping_deleted, capitalized(it, locale)) }
                        ?: resources.getQuantityString(R.plurals.shopping_deleted_many, event.items.size, event.items.size)
                    ) to event.items
            }
            launch {
                if (items == null) {
                    snackbar.showSnackbar(message)
                } else {
                    val result = snackbar.showSnackbar(message, actionLabel = resources.getString(R.string.action_undo), duration = SnackbarDuration.Long)
                    if (result == SnackbarResult.ActionPerformed) viewModel.undo(items)
                }
            }
        }
    }
    val changes by plan.changes.collectAsStateWithLifecycle()
    LaunchedEffect(plan) {
        plan.updated.collect { undo ->
            snackbar.currentSnackbarData?.dismiss()
            launch {
                val result = snackbar.showSnackbar(
                    resources.getString(R.string.plan_change_updated),
                    actionLabel = resources.getString(R.string.action_undo),
                    duration = SnackbarDuration.Long,
                )
                if (result == SnackbarResult.ActionPerformed) plan.undo(undo)
            }
        }
    }
    ShoppingScreen(
        state = state,
        snackbar = snackbar,
        notice = if (changes.isEmpty) null else ({ PlanNotice(changes, onUpdate = plan::update, onNotNow = { plan.dismiss() }) }),
        actions = ShoppingActions(
            onBack = onBack,
            onCheck = { row, on -> viewModel.setChecked(row, on) },
            onAdd = { viewModel.add(it) },
            onEdit = { id, text -> viewModel.edit(id, text) },
            onDelete = { viewModel.delete(it) },
            onToggleSelected = viewModel::toggleSelected,
            onClearSelection = viewModel::clearSelection,
            onDeleteSelected = viewModel::deleteSelected,
            onMergeSelected = viewModel::mergeSelected,
            onSplitSelected = viewModel::splitSelected,
            onClearChecked = { viewModel.clearChecked() },
            onClearAll = { viewModel.clearAll() },
            onView = { viewModel.setView(it) },
            onMoveSelected = viewModel::moveSelected,
            onRemoveRecipe = { key, title -> viewModel.removeRecipe(key, title) },
            onCartCollapsed = { viewModel.setCartCollapsed(it) },
            onPantry = onPantry,
            onExport = { exporter.export(state.list, it, resources) },
        ),
    )
    ShoppingExportOutput(exporter, snackbar)
}

private fun capitalized(name: String, locale: Locale) = name.replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }

/** Which dialog is open: a new item, or the item with this id. */
private sealed interface ItemDialog {
    data object New : ItemDialog

    data class Edit(val id: String, val text: String) : ItemDialog
}

/**
 * The shopping list (SHOP-2, Phase 8.17), a full page from the Library's header. One row per thing to buy, merged from
 * every recipe and typed item. Rows follow Forkcast's entries: a tap ticks the whole row, swipe deletes with Undo,
 * long-press selects with the Library's selection bar. The row's ⓘ shows which recipes it's for.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShoppingScreen(
    state: ShoppingUiState,
    actions: ShoppingActions,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    /** "Your plan changed", above the list; null when they agree. */
    notice: (@Composable () -> Unit)? = null,
) {
    var dialog by remember { mutableStateOf<ItemDialog?>(null) }
    var moving by remember { mutableStateOf(false) }
    var confirmClearAll by remember { mutableStateOf(false) }
    var exporting by rememberSaveable { mutableStateOf(false) }
    var info by rememberSaveable { mutableStateOf<String?>(null) }
    if (confirmClearAll) ClearAllDialog(state.list.rows.sumOf { it.items.size }, onDismiss = { confirmClearAll = false }, onConfirm = {
        confirmClearAll = false
        actions.onClearAll()
    })
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            AnimatedContent(
                targetState = state.isSelecting,
                transitionSpec = { fadeIn(Motion.enter(Motion.SHORT)) togetherWith fadeOut(Motion.exit()) },
                label = "topBar",
            ) { selecting ->
                if (selecting) {
                    SelectionBar(state, actions, onEdit = { item, text -> dialog = ItemDialog.Edit(item.id, text) }, onMove = { moving = true })
                } else {
                    ListBar(state, actions, onClearAll = { confirmClearAll = true }, onExport = { exporting = true })
                }
            }
        },
        floatingActionButton = {
            AnimatedVisibility(
                visible = !state.isSelecting,
                enter = scaleIn(Motion.enter(), initialScale = 0.8f) + fadeIn(Motion.enter()),
                exit = scaleOut(Motion.exit(), targetScale = 0.8f) + fadeOut(Motion.exit()),
            ) {
                val label = stringResource(R.string.shopping_add_item)
                ExtendedFloatingActionButton(
                    onClick = { dialog = ItemDialog.New },
                    icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                    text = { Text(label) },
                    modifier = Modifier.semantics { contentDescription = label },
                )
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            when {
                !state.loaded -> Unit
                state.isEmpty -> Empty()
                else -> ShoppingList(state, actions, onInfo = { info = it.key }, modifier = Modifier.widthIn(max = MAX_WIDTH), notice = notice)
            }
        }
    }
    when (val open = dialog) {
        ItemDialog.New -> ItemTextDialog(R.string.shopping_add_item, "", onDismiss = { dialog = null }) {
            actions.onAdd(it)
            dialog = null
        }
        is ItemDialog.Edit -> ItemTextDialog(R.string.shopping_edit_item, open.text, onDismiss = { dialog = null }) {
            actions.onEdit(open.id, it)
            dialog = null
        }
        null -> Unit
    }
    if (moving) {
        MoveDialog(
            onDismiss = { moving = false },
            onMove = {
                moving = false
                actions.onMoveSelected(it)
            },
        )
    }
    state.rows.firstOrNull { it.key == info }?.let { row -> RowSheet(row, onDismiss = { info = null }) }
    if (exporting) {
        ShoppingExportSheet(
            anyInCart = state.anyChecked,
            onExport = {
                exporting = false
                actions.onExport(it)
            },
            onDismiss = { exporting = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ListBar(state: ShoppingUiState, actions: ShoppingActions, onClearAll: () -> Unit, onExport: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    TopAppBar(
        title = { Text(stringResource(R.string.nav_shopping)) },
        navigationIcon = {
            IconButton(onClick = actions.onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.action_back))
            }
        },
        actions = {
            if (!state.isEmpty) {
                Box {
                    IconButton(onClick = { menu = true }) {
                        Icon(painterResource(R.drawable.ic_more_vert), contentDescription = stringResource(R.string.action_more))
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.shopping_export)) },
                            onClick = {
                                menu = false
                                onExport()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.shopping_clear_checked)) },
                            enabled = state.anyChecked,
                            onClick = {
                                menu = false
                                actions.onClearChecked()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.shopping_clear_all)) },
                            onClick = {
                                menu = false
                                onClearAll()
                            },
                        )
                    }
                }
            }
        },
    )
}

@Composable
private fun ClearAllDialog(count: Int, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.shopping_clear_all_title)) },
        text = { Text(pluralStringResource(R.plurals.shopping_clear_all_body, count, count)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.shopping_clear_all_confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Forkcast's selection bar: ×, the count, then Edit for one item, Merge, Split, Move to aisle and Delete. */
@Composable
private fun SelectionBar(state: ShoppingUiState, actions: ShoppingActions, onEdit: (ShoppingItem, String) -> Unit, onMove: () -> Unit) {
    val editable = state.editable
    val editText = editable?.let { shoppingText(it) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .statusBarsPadding()
            .padding(horizontal = 4.dp, vertical = 8.dp),
    ) {
        IconButton(onClick = actions.onClearSelection) {
            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.action_clear_selection))
        }
        val count = state.selection.size
        Text(
            pluralStringResource(R.plurals.shopping_selected_count, count, count),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
        if (editable != null && editText != null) {
            IconButton(onClick = { onEdit(editable, editText) }) {
                Icon(painterResource(R.drawable.ic_edit), stringResource(R.string.shopping_edit_item))
            }
        }
        if (state.canMerge) {
            IconButton(onClick = actions.onMergeSelected) {
                Icon(painterResource(R.drawable.ic_merge), stringResource(R.string.shopping_merge))
            }
        }
        if (state.splittable != null) {
            IconButton(onClick = actions.onSplitSelected) {
                Icon(painterResource(R.drawable.ic_call_split), stringResource(R.string.shopping_split))
            }
        }
        IconButton(onClick = onMove) {
            Icon(painterResource(R.drawable.ic_label), stringResource(R.string.shopping_move))
        }
        IconButton(onClick = actions.onDeleteSelected) {
            Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.recipe_delete))
        }
    }
}

@Composable
private fun Empty() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 48.dp),
    ) {
        Icon(painterResource(R.drawable.ic_shopping_cart), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
        Text(stringResource(R.string.shopping_empty_title), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(
            stringResource(R.string.shopping_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

private val MAX_WIDTH = 720.dp
