package app.forkbook.ui.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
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
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.domain.ask.AskFit
import app.forkbook.core.domain.ask.AskResults
import app.forkbook.core.model.RecipeSummary
import app.forkbook.ui.ask.AskAiButtons
import app.forkbook.ui.ask.AskAiCard
import app.forkbook.ui.ask.AskAiOffer
import app.forkbook.ui.common.SwipeToDelete
import app.forkbook.ui.format.Formats
import app.forkbook.ui.recipe.CoverImage
import app.forkbook.ui.recipe.OriginTag
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@Composable
internal fun RecipeList(
    recipes: List<RecipeSummary>,
    actions: LibraryActions,
    selectedId: String?,
    selection: Set<String>,
    ask: AskResults? = null,
    aiOffer: AskAiOffer? = null,
    notices: (@Composable () -> Unit)? = null,
    groups: List<GroupSection>? = null,
    /** Reorder on the Pinned heading is open (LIB-13): pinned rows get a handle and nothing else. */
    reordering: Boolean = false,
) {
    val state = rememberLazyListState()
    val reorder = rememberReorderableLazyListState(state) { from, to -> actions.onMovePin(from.key as String, to.key as String) }
    KeepAtTop(recipes, groups?.map { it.key }, { state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0 }) { state.requestScrollToItem(0) }
    // The card is added above results already on screen: bring it into view, as Forkcast's search does.
    val few = aiOffer != null && fewMatches(recipes, ask)
    LaunchedEffect(few) { if (few) state.animateScrollToItem(0) }
    val sections = groups?.map { it.recipes } ?: askSections(recipes, ask)
    val title = ask?.let { askTitle(it) }
    val subtitle = ask?.let { askSubtitle(it) }
    val partly = stringResource(R.string.ask_partly)
    LazyColumn(
        state = state,
        contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 4.dp, bottom = FAB_CLEARANCE),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (notices != null) item(key = "notices") { Column(Modifier.padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 8.dp)) { notices() } }
        if (few) item(key = "ask-ai-top") { AskAiCard(aiOffer!!, Modifier.padding(horizontal = 8.dp)) }
        if (title != null) item(key = "ask-title") { AskTitle(title, subtitle, Modifier.padding(horizontal = 8.dp)) }
        sections.forEachIndexed { index, section ->
            if (index > 0 && groups == null) item(key = "ask-partly") { AskSectionTitle(partly, Modifier.padding(start = 8.dp, top = 8.dp)) }
            val heading = groups?.getOrNull(index)
            if (heading?.title != null) {
                item(key = heading.key) {
                    GroupHeading(
                        heading,
                        Modifier.animateItem().padding(start = 8.dp, end = 16.dp, top = if (index > 0) 12.dp else 0.dp),
                        reordering = reordering,
                        onReorder = actions.onReorderPins.takeIf { heading.pinned },
                    )
                }
            }
            // The part under Pinned has no heading when the Library isn't grouped: a line ends Pinned instead.
            if (heading != null && heading.title == null && index > 0) {
                item(key = "pinned-end") { HorizontalDivider(Modifier.animateItem().padding(horizontal = 8.dp, vertical = 8.dp)) }
            }
            if (heading?.pinned == true && reordering) {
                items(section, key = { it.id }) { recipe ->
                    ReorderableItem(reorder, key = recipe.id) { dragging ->
                        PinnedReorderRow(recipe, dragging, Modifier.draggableHandle(), actions)
                    }
                }
                return@forEachIndexed
            }
            items(section, key = { it.id }) { recipe ->
                SwipeToDelete(
                    stringResource(R.string.recipe_delete),
                    enabled = selection.isEmpty(),
                    onDelete = { actions.onDelete(recipe.id) },
                    modifier = Modifier.animateItem(),
                ) {
                    RecipeRow(
                        recipe,
                        fit = ask?.fits?.get(recipe.id),
                        showPin = ask != null && recipe.isPinned,
                        open = recipe.id == selectedId,
                        selecting = selection.isNotEmpty(),
                        selected = recipe.id in selection,
                        onClick = { actions.onOpen(recipe.id) },
                        onLongClick = { actions.onToggleSelected(recipe.id) },
                        onDelete = { actions.onDelete(recipe.id) },
                    )
                }
            }
        }
        if (aiOffer != null && !few) item(key = "ask-ai-end") { AskAiButtons(aiOffer, Modifier.padding(horizontal = 8.dp)) }
    }
}


/**
 * The recipes matching every word, then the ones matching some ("Partly matching"). With none matching every word, the
 * heading still shows, above them all, so "italian dessert" doesn't read as if Italian mains were desserts.
 */
private fun askSections(recipes: List<RecipeSummary>, ask: AskResults?): List<List<RecipeSummary>> {
    val full = ask?.fullMatches ?: return listOf(recipes)
    return when {
        full == 0 && recipes.isNotEmpty() -> listOf(emptyList(), recipes)
        full in 1 until recipes.size -> listOf(recipes.take(full), recipes.drop(full))
        else -> listOf(recipes)
    }
}

@Composable
private fun AskTitle(title: String, subtitle: String?, modifier: Modifier = Modifier) {
    Column(modifier) {
        AskSectionTitle(title)
        subtitle?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 4.dp))
        }
    }
}

/**
 * A lazy list keeps its first row in place, so a recipe Undo puts back at the top would land out of sight. At the top,
 * the list stays at the top. Runs while composing, before the list measures, which is when the request has to come.
 */
@Composable
private fun KeepAtTop(recipes: List<RecipeSummary>, headings: List<String>?, atTop: () -> Boolean, scrollToTop: () -> Unit) {
    val seen = remember { Seen(recipes, headings) }
    // Headings count too: Group by puts one above the first recipe, and the list would otherwise follow that recipe down.
    if (seen.recipes !== recipes || seen.headings != headings) {
        if (atTop()) scrollToTop()
        seen.recipes = recipes
        seen.headings = headings
    }
}

/** The list and headings last laid out. Not state: changing them mustn't compose again. */
private class Seen(var recipes: List<RecipeSummary>, var headings: List<String>?)

@OptIn(ExperimentalFoundationApi::class)
@Composable
@Suppress("LongParameterList") // A row's state and its actions.
private fun RecipeRow(
    recipe: RecipeSummary,
    fit: AskFit?,
    showPin: Boolean,
    open: Boolean,
    selecting: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val container = if (open || selected) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.background
    val deleteLabel = stringResource(R.string.recipe_delete)
    val selectLabel = stringResource(R.string.library_select)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(container)
            .combinedClickable(role = Role.Button, onClick = onClick, onLongClick = onLongClick, onLongClickLabel = selectLabel)
            .semantics {
                this.selected = selected
                customActions = listOf(CustomAccessibilityAction(deleteLabel) { onDelete(); true })
            }
            .padding(8.dp),
    ) {
        if (selecting) SelectionMark(selected)
        CoverImage(recipe.coverImagePath, Modifier.size(64.dp), corner = 10.dp, iconSize = 24.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                recipe.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Numbers(recipe, fit)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OriginTag(recipe.origin, recipe.sourcePlatform, Modifier.weight(1f, fill = false))
                recipe.totalMin?.let { TimeLabel(it) }
            }
        }
        if (showPin) PinMark()
        if (recipe.isFavorite) {
            Icon(
                painterResource(R.drawable.ic_star),
                contentDescription = stringResource(R.string.recipe_favorite_on),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** The small pin on a search result: search ignores pins, but still says which recipes are pinned (LIB-13). */
@Composable
private fun PinMark(modifier: Modifier = Modifier) {
    Icon(
        painterResource(R.drawable.ic_push_pin),
        contentDescription = stringResource(R.string.recipe_pin_on),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.size(18.dp),
    )
}

/**
 * A pinned recipe while Reorder is open (LIB-13): the editor's handle on the right, Move up and Move down for TalkBack.
 * Taps do nothing here, so a drag can't open the recipe by mistake.
 */
@Composable
private fun PinnedReorderRow(recipe: RecipeSummary, dragging: Boolean, handle: Modifier, actions: LibraryActions) {
    val moveUp = stringResource(R.string.editor_move_up)
    val moveDown = stringResource(R.string.editor_move_down)
    val container = if (dragging) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surfaceContainerLow
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .heightIn(min = 64.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(container)
            .semantics(mergeDescendants = true) {
                customActions = listOf(
                    CustomAccessibilityAction(moveUp) { actions.onMovePinBy(recipe.id, -1); true },
                    CustomAccessibilityAction(moveDown) { actions.onMovePinBy(recipe.id, 1); true },
                )
            }
            .padding(start = 8.dp, top = 6.dp, bottom = 6.dp),
    ) {
        CoverImage(recipe.coverImagePath, Modifier.size(48.dp), corner = 8.dp, iconSize = 20.dp)
        Text(
            recipe.title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Icon(
            painterResource(R.drawable.ic_drag_handle),
            contentDescription = stringResource(R.string.editor_reorder),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = handle.padding(12.dp),
        )
    }
}

/** Per serving (planning/DESIGN.md §5), and how it fits the Ask bar's targets. Each line wraps rather than cut a number. */
@Composable
private fun Numbers(recipe: RecipeSummary, fit: AskFit?) {
    rowNutrition(recipe)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    fitText(fit)?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface) }
}

/** Forkcast's mark: color is never the only sign of what's selected. */
@Composable
private fun SelectionMark(selected: Boolean, modifier: Modifier = Modifier) {
    Icon(
        painterResource(if (selected) R.drawable.ic_check else R.drawable.ic_remove),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.size(20.dp),
    )
}

@Composable
internal fun RecipeGrid(
    recipes: List<RecipeSummary>,
    actions: LibraryActions,
    selection: Set<String>,
    ask: AskResults? = null,
    aiOffer: AskAiOffer? = null,
    notices: (@Composable () -> Unit)? = null,
    groups: List<GroupSection>? = null,
) {
    val state = rememberLazyGridState()
    KeepAtTop(recipes, groups?.map { it.key }, { state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0 }) { state.requestScrollToItem(0) }
    val few = aiOffer != null && fewMatches(recipes, ask)
    LaunchedEffect(few) { if (few) state.animateScrollToItem(0) }
    val sections = groups?.map { it.recipes } ?: askSections(recipes, ask)
    val title = ask?.let { askTitle(it) }
    val subtitle = ask?.let { askSubtitle(it) }
    val partly = stringResource(R.string.ask_partly)
    LazyVerticalGrid(
        state = state,
        columns = GridCells.Adaptive(minSize = 160.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = FAB_CLEARANCE),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (notices != null) item(key = "notices", span = { GridItemSpan(maxLineSpan) }) { notices() }
        if (few) item(key = "ask-ai-top", span = { GridItemSpan(maxLineSpan) }) { AskAiCard(aiOffer!!) }
        if (title != null) item(key = "ask-title", span = { GridItemSpan(maxLineSpan) }) { AskTitle(title, subtitle) }
        sections.forEachIndexed { index, section ->
            if (index > 0 && groups == null) item(key = "ask-partly", span = { GridItemSpan(maxLineSpan) }) { AskSectionTitle(partly) }
            val heading = groups?.getOrNull(index)
            if (heading != null && heading.title == null && index > 0) {
                item(key = "pinned-end", span = { GridItemSpan(maxLineSpan) }) { HorizontalDivider(Modifier.animateItem()) }
            }
            if (heading?.title != null) {
                item(key = heading.key, span = { GridItemSpan(maxLineSpan) }) {
                    GroupHeading(heading, Modifier.animateItem(), onReorder = actions.onReorderPins.takeIf { heading.pinned })
                }
            }
            items(section, key = { it.id }) { recipe ->
                GridCard(recipe, ask?.fits?.get(recipe.id), ask != null && recipe.isPinned, recipe.id in selection, selection.isNotEmpty(), actions, Modifier.animateItem())
            }
        }
        if (aiOffer != null && !few) item(key = "ask-ai-end", span = { GridItemSpan(maxLineSpan) }) { AskAiButtons(aiOffer) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
@Suppress("LongParameterList") // A card's state and its actions.
private fun GridCard(
    recipe: RecipeSummary,
    fit: AskFit?,
    showPin: Boolean,
    selected: Boolean,
    selecting: Boolean,
    actions: LibraryActions,
    modifier: Modifier = Modifier,
) {
    val deleteLabel = stringResource(R.string.recipe_delete)
    val selectLabel = stringResource(R.string.library_select)
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .combinedClickable(
                role = Role.Button,
                onClick = { actions.onOpen(recipe.id) },
                onLongClick = { actions.onToggleSelected(recipe.id) },
                onLongClickLabel = selectLabel,
            )
            .semantics {
                this.selected = selected
                customActions = listOf(CustomAccessibilityAction(deleteLabel) { actions.onDelete(recipe.id); true })
            },
    ) {
        Box {
            CoverImage(recipe.coverImagePath, Modifier.fillMaxWidth().aspectRatio(4f / 3f))
            if (recipe.isFavorite || showPin) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f), RoundedCornerShape(10.dp))
                        .padding(3.dp),
                ) {
                    if (showPin) PinMark()
                    if (recipe.isFavorite) {
                        Icon(
                            painterResource(R.drawable.ic_star),
                            contentDescription = stringResource(R.string.recipe_favorite_on),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            if (selecting) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .size(28.dp)
                        .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape),
                ) { SelectionMark(selected) }
            }
        }
        Text(
            recipe.title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Numbers(recipe, fit)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OriginTag(recipe.origin, recipe.sourcePlatform, Modifier.weight(1f, fill = false))
            recipe.totalMin?.let { TimeLabel(it) }
        }
    }
}

@Composable
private fun TimeLabel(minutes: Int) {
    val locale = LocalConfiguration.current.locales[0]
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Icon(
            painterResource(R.drawable.ic_schedule),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(14.dp),
        )
        Text(
            Formats.duration(minutes, locale),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

private val FAB_CLEARANCE = 96.dp
