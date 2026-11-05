package app.forkbook.ui.shopping

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.R
import app.forkbook.core.domain.shopping.ShoppingHeading
import app.forkbook.core.model.Aisle
import app.forkbook.core.model.ShoppingItem
import app.forkbook.core.model.ShoppingView
import app.forkbook.ui.common.SwipeToDelete
import app.forkbook.ui.theme.Motion
import kotlinx.coroutines.launch

/** What the shopping list can ask for. */
data class ShoppingActions(
    val onBack: () -> Unit = {},
    val onCheck: (String, Boolean) -> Unit = { _, _ -> },
    val onAdd: (String) -> Unit = {},
    val onEdit: (String, String) -> Unit = { _, _ -> },
    val onDelete: (String) -> Unit = {},
    val onToggleSelected: (String) -> Unit = {},
    val onClearSelection: () -> Unit = {},
    val onDeleteSelected: () -> Unit = {},
    val onClearChecked: () -> Unit = {},
    /** After the confirmation. */
    val onClearAll: () -> Unit = {},
    /** By recipe, By aisle, A to Z or Order added. */
    val onView: (ShoppingView) -> Unit = {},
    /** "Move to aisle" for everything selected; remembered for those foods. */
    val onMoveSelected: (Aisle) -> Unit = {},
)

@Composable
fun ShoppingRoute(onBack: () -> Unit, viewModel: ShoppingViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    BackHandler(enabled = state.isSelecting) { viewModel.clearSelection() }
    LaunchedEffect(viewModel) {
        viewModel.event.collect { event ->
            snackbar.currentSnackbarData?.dismiss()
            val items = when (event) {
                is ShoppingEvent.Moved -> {
                    launch { snackbar.showSnackbar(resources.getString(R.string.shopping_moved, resources.getString(aisleName(event.aisle)))) }
                    return@collect
                }
                is ShoppingEvent.Cleared -> event.items
                is ShoppingEvent.ClearedAll -> event.items
                is ShoppingEvent.Deleted -> event.items
            }
            val message = when (event) {
                is ShoppingEvent.Cleared -> resources.getQuantityString(R.plurals.shopping_cleared, items.size, items.size)
                is ShoppingEvent.ClearedAll -> resources.getQuantityString(R.plurals.shopping_cleared_all, items.size, items.size)
                else -> items.singleOrNull()?.let { resources.getString(R.string.shopping_deleted, it.text) }
                    ?: resources.getQuantityString(R.plurals.shopping_deleted_many, items.size, items.size)
            }
            launch {
                val result = snackbar.showSnackbar(message, actionLabel = resources.getString(R.string.action_undo), duration = SnackbarDuration.Long)
                if (result == SnackbarResult.ActionPerformed) viewModel.undo(items)
            }
        }
    }
    ShoppingScreen(
        state = state,
        snackbar = snackbar,
        actions = ShoppingActions(
            onBack = onBack,
            onCheck = { id, on -> viewModel.setChecked(id, on) },
            onAdd = { viewModel.add(it) },
            onEdit = { id, text -> viewModel.edit(id, text) },
            onDelete = { viewModel.delete(it) },
            onToggleSelected = viewModel::toggleSelected,
            onClearSelection = viewModel::clearSelection,
            onDeleteSelected = viewModel::deleteSelected,
            onClearChecked = { viewModel.clearChecked() },
            onClearAll = { viewModel.clearAll() },
            onView = { viewModel.setView(it) },
            onMoveSelected = viewModel::moveSelected,
        ),
    )
}

/** Which dialog is open: a new item, or the item with this id. */
private sealed interface ItemDialog {
    data object New : ItemDialog

    data class Edit(val id: String, val text: String) : ItemDialog
}

/**
 * The shopping list (SHOP-2), a full page from the Library's header. Rows follow Forkcast's entries: a tap ticks the
 * whole row, swipe deletes with Undo, long-press selects with the Library's selection bar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShoppingScreen(state: ShoppingUiState, actions: ShoppingActions, snackbar: SnackbarHostState = remember { SnackbarHostState() }) {
    var dialog by remember { mutableStateOf<ItemDialog?>(null) }
    var menu by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf(false) }
    var confirmClearAll by remember { mutableStateOf(false) }
    if (confirmClearAll) {
        val count = state.items.size
        AlertDialog(
            onDismissRequest = { confirmClearAll = false },
            title = { Text(stringResource(R.string.shopping_clear_all_title)) },
            text = { Text(pluralStringResource(R.plurals.shopping_clear_all_body, count, count)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearAll = false
                    actions.onClearAll()
                }) { Text(stringResource(R.string.shopping_clear_all_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirmClearAll = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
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
                                                confirmClearAll = true
                                            },
                                        )
                                    }
                                }
                            }
                        },
                    )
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
                else -> Column(Modifier.widthIn(max = MAX_WIDTH)) {
                    ViewChip(state.view, actions.onView, Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp))
                    ShoppingList(state, actions)
                }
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
}


@Composable
private fun ShoppingList(state: ShoppingUiState, actions: ShoppingActions, modifier: Modifier = Modifier) {
    LazyColumn(
        contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 4.dp, bottom = FAB_CLEARANCE),
        modifier = modifier.fillMaxSize(),
    ) {
        state.groups.forEach { group ->
            group.heading?.let { heading -> item(key = "group-${group.key}") { GroupTitle(heading, Modifier.animateItem()) } }
            items(group.items, key = { it.id }) { item ->
                SwipeToDelete(stringResource(R.string.shopping_delete), enabled = !state.isSelecting, onDelete = { actions.onDelete(item.id) }, modifier = Modifier.animateItem()) {
                    ItemRow(item, selecting = state.isSelecting, selected = item.id in state.selection, actions = actions)
                }
            }
        }
    }
}

@Composable
private fun GroupTitle(heading: ShoppingHeading, modifier: Modifier = Modifier) {
    Text(
        when (heading) {
            is ShoppingHeading.Recipe -> heading.title
            ShoppingHeading.Typed -> stringResource(R.string.shopping_your_items)
            is ShoppingHeading.InAisle -> stringResource(aisleName(heading.aisle))
        },
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 8.dp, end = 8.dp, top = 16.dp, bottom = 4.dp).semantics { heading() },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ItemRow(item: ShoppingItem, selecting: Boolean, selected: Boolean, actions: ShoppingActions) {
    val text = shoppingText(item)
    val deleteLabel = stringResource(R.string.shopping_delete)
    val selectLabel = stringResource(R.string.library_select)
    val container = if (selected) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.background
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(container)
            .combinedClickable(
                onClick = { if (selecting) actions.onToggleSelected(item.id) else actions.onCheck(item.id, !item.checked) },
                onLongClick = { actions.onToggleSelected(item.id) },
                onLongClickLabel = selectLabel,
            )
            .semantics {
                if (selecting) {
                    this.selected = selected
                } else {
                    role = Role.Checkbox
                    toggleableState = ToggleableState(item.checked)
                }
                customActions = listOf(CustomAccessibilityAction(deleteLabel) { actions.onDelete(item.id); true })
            }
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Checkbox(checked = item.checked, onCheckedChange = null, modifier = Modifier.padding(end = 12.dp))
        // Checked is said by the box and the strike-through, not by color alone (CLAUDE.md rule 18).
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge.copy(textDecoration = if (item.checked) TextDecoration.LineThrough else null),
            color = if (item.checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

/** Forkcast's selection bar: ×, the count, then Edit for one item, Move to aisle and Delete. */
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
private val FAB_CLEARANCE = 96.dp
