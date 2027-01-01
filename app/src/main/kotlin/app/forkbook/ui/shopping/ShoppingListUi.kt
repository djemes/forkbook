package app.forkbook.ui.shopping

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.domain.shopping.ListRecipe
import app.forkbook.core.domain.shopping.ShoppingRow
import app.forkbook.ui.common.ShowFromTop
import app.forkbook.ui.common.SwipeToDelete

// The shopping list's body (Phase 8.17): the view and recipe chips, the rows by aisle, "Probably have" and "In cart".

@Composable
internal fun ShoppingList(
    state: ShoppingUiState,
    actions: ShoppingActions,
    onInfo: (ShoppingRow) -> Unit,
    modifier: Modifier = Modifier,
    notice: (@Composable () -> Unit)? = null,
) {
    var staplesShown by rememberSaveable { mutableStateOf(false) }
    val list = state.list
    val scroll = rememberLazyListState()
    val card = notice != null && !state.isSelecting
    ShowFromTop(card, { scroll.firstVisibleItemIndex == 0 && scroll.firstVisibleItemScrollOffset == 0 }) { scroll.requestScrollToItem(0) }
    LazyColumn(
        state = scroll,
        contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 4.dp, bottom = FAB_CLEARANCE),
        modifier = modifier.fillMaxSize(),
    ) {
        if (notice != null && card) item(key = "plan") { Box(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) { notice() } }
        item(key = "chips") { ListChips(state, actions) }
        list.sections.forEach { section ->
            section.aisle?.let { aisle -> item(key = "aisle-${aisle.name}") { GroupTitle(stringResource(aisleName(aisle)), Modifier.animateItem()) } }
            rows(section.rows, state, actions, onInfo)
        }
        if (list.probablyHave.isNotEmpty()) {
            item(key = "staples") {
                FoldTitle(stringResource(R.string.shopping_probably_have, list.probablyHave.size), shown = staplesShown, Modifier.animateItem()) {
                    staplesShown = !staplesShown
                }
            }
            if (staplesShown) {
                item(key = "staples-hint") { StaplesHint(actions.onPantry, Modifier.animateItem()) }
                rows(list.probablyHave, state, actions, onInfo)
            }
        }
        if (list.inCart.isNotEmpty()) {
            item(key = "cart") {
                FoldTitle(stringResource(R.string.shopping_in_cart, list.inCart.size), shown = !state.cartCollapsed, Modifier.animateItem()) {
                    actions.onCartCollapsed(!state.cartCollapsed)
                }
            }
            if (!state.cartCollapsed) rows(list.inCart, state, actions, onInfo)
        }
    }
}

private fun LazyListScope.rows(rows: List<ShoppingRow>, state: ShoppingUiState, actions: ShoppingActions, onInfo: (ShoppingRow) -> Unit) {
    items(rows, key = { it.key }) { row ->
        SwipeToDelete(stringResource(R.string.shopping_delete), enabled = !state.isSelecting, onDelete = { actions.onDelete(row) }, modifier = Modifier.animateItem()) {
            ItemRow(row, selecting = state.isSelecting, selected = row.key in state.selection, actions = actions, onInfo = { onInfo(row) })
        }
    }
}

/** The view chip, then one chip per recipe on the list with its ×. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ListChips(state: ShoppingUiState, actions: ShoppingActions) {
    Column(Modifier.padding(horizontal = 8.dp)) {
        ViewChip(state.view, actions.onView)
        if (state.list.recipes.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
                Text(
                    stringResource(R.string.shopping_from),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
                state.list.recipes.forEach { RecipeChip(it, actions) }
            }
        }
    }
}

@Composable
private fun RecipeChip(recipe: ListRecipe, actions: ShoppingActions) {
    val remove = stringResource(R.string.shopping_remove_recipe, recipe.title)
    AssistChip(
        onClick = { actions.onRemoveRecipe(recipe.key, recipe.title) },
        label = { Text(recipe.title) },
        trailingIcon = { Icon(painterResource(R.drawable.ic_close), contentDescription = null, modifier = Modifier.size(18.dp)) },
        modifier = Modifier.semantics { contentDescription = remove },
    )
}

@Composable
private fun GroupTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 8.dp, end = 8.dp, top = 16.dp, bottom = 4.dp).semantics { heading() },
    )
}

/** A heading that folds its rows away: "In cart (3)", with the chevron and its state said aloud. */
@Composable
private fun FoldTitle(text: String, shown: Boolean, modifier: Modifier = Modifier, onToggle: () -> Unit) {
    val state = stringResource(if (shown) R.string.shopping_section_shown else R.string.shopping_section_folded)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onToggle)
            .semantics {
                heading()
                stateDescription = state
            }
            .padding(horizontal = 8.dp),
    ) {
        Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
        Icon(painterResource(if (shown) R.drawable.ic_expand_less else R.drawable.ic_expand_more), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun StaplesHint(onPantry: () -> Unit, modifier: Modifier = Modifier) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.fillMaxWidth().padding(start = 8.dp)) {
        Text(
            stringResource(R.string.shopping_probably_have_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onPantry) { Text(stringResource(R.string.settings_pantry)) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ItemRow(row: ShoppingRow, selecting: Boolean, selected: Boolean, actions: ShoppingActions, onInfo: () -> Unit) {
    val text = rowText(row)
    val uses = usesText(row)
    val deleteLabel = stringResource(R.string.shopping_delete)
    val selectLabel = stringResource(R.string.library_select)
    val container = if (selected) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.background
    val checked = row.checked
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(container),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 56.dp)
                .combinedClickable(
                    onClick = { if (selecting) actions.onToggleSelected(row.key) else actions.onCheck(row, !checked) },
                    onLongClick = { actions.onToggleSelected(row.key) },
                    onLongClickLabel = selectLabel,
                )
                .semantics(mergeDescendants = true) {
                    if (selecting) {
                        this.selected = selected
                    } else {
                        role = Role.Checkbox
                        toggleableState = ToggleableState(checked)
                    }
                    customActions = listOf(CustomAccessibilityAction(deleteLabel) { actions.onDelete(row); true })
                }
                .padding(start = 8.dp, top = 4.dp, bottom = 4.dp),
        ) {
            Checkbox(checked = checked, onCheckedChange = null, modifier = Modifier.padding(end = 12.dp))
            Column(Modifier.weight(1f)) {
                // Checked is said by the box and the strike-through, not by color alone (CLAUDE.md rule 18).
                Text(
                    text,
                    style = MaterialTheme.typography.bodyLarge.copy(textDecoration = if (checked) TextDecoration.LineThrough else null),
                    color = if (checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                )
                uses?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        if (row.items.any { it.fromRecipe } || row.items.size > 1) {
            IconButton(onClick = onInfo, enabled = !selecting) {
                Icon(painterResource(R.drawable.ic_info), stringResource(R.string.shopping_info, row.name), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** The row's ⓘ: which recipes it's for, each with its own line at the servings it was added at. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RowSheet(row: ShoppingRow, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        RowSheetContent(row)
    }
}

@Composable
internal fun RowSheetContent(row: ShoppingRow) {
    val locale = LocalConfiguration.current.locales[0]
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
    ) {
        Text(rowName(row, locale), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        amountText(row.amount)?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        row.items.groupBy { it.recipeTitle }.forEach { (title, items) ->
            Text(
                title ?: stringResource(R.string.shopping_your_items),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 12.dp),
            )
            items.forEach { Text(shoppingText(it), style = MaterialTheme.typography.bodyLarge) }
        }
        if (row.estimate) {
            Text(
                stringResource(R.string.shopping_info_estimate),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

private val FAB_CLEARANCE = 96.dp
