package app.forkbook.ui.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxDefaults
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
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
import app.forkbook.ui.format.Formats
import app.forkbook.ui.recipe.CoverImage
import app.forkbook.ui.recipe.OriginBadge

@Composable
internal fun RecipeList(
    recipes: List<RecipeSummary>,
    actions: LibraryActions,
    selectedId: String?,
    selection: Set<String>,
    ask: AskResults? = null,
    aiOffer: AskAiOffer? = null,
) {
    val state = rememberLazyListState()
    KeepAtTop(recipes, { state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0 }) { state.requestScrollToItem(0) }
    // The card is added above results already on screen: bring it into view, as Forkcast's search does.
    val few = aiOffer != null && fewMatches(recipes, ask)
    LaunchedEffect(few) { if (few) state.animateScrollToItem(0) }
    val sections = askSections(recipes, ask)
    val title = ask?.let { askTitle(it) }
    val subtitle = ask?.let { askSubtitle(it) }
    val partly = stringResource(R.string.ask_partly)
    LazyColumn(
        state = state,
        contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 4.dp, bottom = FAB_CLEARANCE),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (few) item(key = "ask-ai-top") { AskAiCard(aiOffer!!, Modifier.padding(horizontal = 8.dp)) }
        if (title != null) item(key = "ask-title") { AskTitle(title, subtitle, Modifier.padding(horizontal = 8.dp)) }
        sections.forEachIndexed { index, section ->
            if (index > 0) item(key = "ask-partly") { AskSectionTitle(partly, Modifier.padding(start = 8.dp, top = 8.dp)) }
            items(section, key = { it.id }) { recipe ->
                SwipeToDelete(enabled = selection.isEmpty(), onDelete = { actions.onDelete(recipe.id) }, modifier = Modifier.animateItem()) {
                    RecipeRow(
                        recipe,
                        fit = ask?.fits?.get(recipe.id),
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
 * Forkcast's "few results": fewer than [FEW_MATCHES] recipes match every word of the request (and fit its targets), so
 * the AI's ideas move to the top.
 */
internal fun fewMatches(recipes: List<RecipeSummary>, ask: AskResults?): Boolean = (ask?.fullMatches ?: recipes.size) < FEW_MATCHES

private const val FEW_MATCHES = 3

/** The recipes matching every word, then the ones matching some ("Partly matching"). */
private fun askSections(recipes: List<RecipeSummary>, ask: AskResults?): List<List<RecipeSummary>> {
    val full = ask?.fullMatches ?: return listOf(recipes)
    return if (full in 1 until recipes.size) listOf(recipes.take(full), recipes.drop(full)) else listOf(recipes)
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
private fun KeepAtTop(recipes: List<RecipeSummary>, atTop: () -> Boolean, scrollToTop: () -> Unit) {
    val seen = remember { Seen(recipes) }
    if (seen.recipes !== recipes) {
        if (atTop()) scrollToTop()
        seen.recipes = recipes
    }
}

/** The list last laid out. Not state: changing it mustn't compose again. */
private class Seen(var recipes: List<RecipeSummary>)

/**
 * Swipe a row left to delete, with Undo (LIB-10). Remembered, not saved like the usual state: a restored recipe comes
 * back under the same key, and a saved state would bring it back already swiped away.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeToDelete(enabled: Boolean, onDelete: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val threshold = SwipeToDismissBoxDefaults.positionalThreshold
    val dismiss = remember { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, threshold) }
    SwipeToDismissBox(
        state = dismiss,
        modifier = modifier.padding(vertical = 2.dp),
        enableDismissFromStartToEnd = false,
        gesturesEnabled = enabled,
        onDismiss = { if (it == SwipeToDismissBoxValue.EndToStart) onDelete() },
        backgroundContent = {
            Box(
                contentAlignment = Alignment.CenterEnd,
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(12.dp))
                    .padding(end = 16.dp),
            ) {
                Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.recipe_delete), tint = MaterialTheme.colorScheme.onErrorContainer)
            }
        },
        content = content,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecipeRow(
    recipe: RecipeSummary,
    fit: AskFit?,
    open: Boolean,
    selecting: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDelete: () -> Unit,
) {
    // Not secondaryContainer: the origin badge uses it and would vanish on a selected row.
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
                OriginBadge(recipe.origin, recipe.sourcePlatform, Modifier.weight(1f, fill = false))
                recipe.totalMin?.let { TimeLabel(it) }
            }
        }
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
internal fun RecipeGrid(recipes: List<RecipeSummary>, actions: LibraryActions, selection: Set<String>, ask: AskResults? = null, aiOffer: AskAiOffer? = null) {
    val state = rememberLazyGridState()
    KeepAtTop(recipes, { state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0 }) { state.requestScrollToItem(0) }
    val few = aiOffer != null && fewMatches(recipes, ask)
    LaunchedEffect(few) { if (few) state.animateScrollToItem(0) }
    val sections = askSections(recipes, ask)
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
        if (few) item(key = "ask-ai-top", span = { GridItemSpan(maxLineSpan) }) { AskAiCard(aiOffer!!) }
        if (title != null) item(key = "ask-title", span = { GridItemSpan(maxLineSpan) }) { AskTitle(title, subtitle) }
        sections.forEachIndexed { index, section ->
            if (index > 0) item(key = "ask-partly", span = { GridItemSpan(maxLineSpan) }) { AskSectionTitle(partly) }
            items(section, key = { it.id }) { recipe ->
                GridCard(recipe, ask?.fits?.get(recipe.id), recipe.id in selection, selection.isNotEmpty(), actions, Modifier.animateItem())
            }
        }
        if (aiOffer != null && !few) item(key = "ask-ai-end", span = { GridItemSpan(maxLineSpan) }) { AskAiButtons(aiOffer) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
@Suppress("LongParameterList") // A card's state and its actions.
private fun GridCard(recipe: RecipeSummary, fit: AskFit?, selected: Boolean, selecting: Boolean, actions: LibraryActions, modifier: Modifier = Modifier) {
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
            if (recipe.isFavorite) {
                Icon(
                    painterResource(R.drawable.ic_star),
                    contentDescription = stringResource(R.string.recipe_favorite_on),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(20.dp),
                )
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
            OriginBadge(recipe.origin, recipe.sourcePlatform, Modifier.weight(1f, fill = false))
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
