package app.forkbook.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.model.LibraryFilters
import app.forkbook.core.model.LibrarySort
import app.forkbook.core.model.RecipeSummary
import app.forkbook.ui.format.Formats
import app.forkbook.ui.recipe.CoverImage
import app.forkbook.ui.recipe.OriginBadge

/** What the Library list can ask for; the route turns these into ViewModel calls or navigation. */
data class LibraryActions(
    val onText: (String) -> Unit = {},
    val onFilters: (LibraryFilters) -> Unit = {},
    val onClear: () -> Unit = {},
    val onSort: (LibrarySort) -> Unit = {},
    val onToggleLayout: () -> Unit = {},
    val onOpen: (String) -> Unit = {},
    val onCreate: () -> Unit = {},
    val onImports: () -> Unit = {},
    val onShopping: () -> Unit = {},
    val onSettings: () -> Unit = {},
)

/** The Library, the one home (NAV-1): header, search, filters, sort, then the recipes as a list or grid (LIB-4, LIB-5, NAV-2). */
@Composable
fun LibraryScreen(
    state: LibraryUiState,
    actions: LibraryActions,
    snackbar: SnackbarHostState,
    selectedId: String? = null,
) {
    var showFilters by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            val label = stringResource(R.string.library_add)
            ExtendedFloatingActionButton(
                onClick = actions.onCreate,
                icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                text = { Text(label) },
                // The button's own text doesn't reach TalkBack: it read only "Button".
                modifier = Modifier.semantics { contentDescription = label },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Header(actions)
            SearchField(state.query.text, actions.onText, Modifier.padding(horizontal = 16.dp))
            ControlsRow(state, actions, onShowFilters = { showFilters = true })
            when {
                !state.loaded -> Unit
                state.recipes.isEmpty() && state.isNarrowed -> NoMatches(actions.onClear)
                state.recipes.isEmpty() -> FirstLibraryCard(actions.onCreate, Modifier.padding(16.dp))
                state.layout == LibraryLayout.GRID -> RecipeGrid(state.recipes, actions.onOpen)
                else -> RecipeList(state.recipes, actions.onOpen, selectedId)
            }
        }
    }

    if (showFilters) {
        LibraryFilterSheet(
            filters = state.query.filters,
            cuisines = state.cuisines,
            tags = state.tags,
            onChange = actions.onFilters,
            onDismiss = { showFilters = false },
        )
    }
}

/** Everything else starts here, like Today's header in Forkcast: no bottom bar or rail at any size. */
@Composable
private fun Header(actions: LibraryActions) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
    ) {
        Text(
            stringResource(R.string.nav_library),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        IconButton(onClick = actions.onShopping) {
            Icon(painterResource(R.drawable.ic_shopping_cart), contentDescription = stringResource(R.string.nav_shopping))
        }
        IconButton(onClick = actions.onSettings) {
            Icon(painterResource(R.drawable.ic_settings), contentDescription = stringResource(R.string.nav_settings))
        }
    }
}

@Composable
private fun SearchField(text: String, onText: (String) -> Unit, modifier: Modifier = Modifier) {
    TextField(
        value = text,
        onValueChange = onText,
        singleLine = true,
        placeholder = { Text(stringResource(R.string.library_search_hint)) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
        trailingIcon = {
            if (text.isNotEmpty()) {
                IconButton(onClick = { onText("") }) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.library_search_clear))
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        shape = RoundedCornerShape(28.dp),
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp),
    )
}

/** The chips wrap at large text and in longer languages, so the layout button always stays on screen. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ControlsRow(state: LibraryUiState, actions: LibraryActions, onShowFilters: () -> Unit) {
    var sortMenu by remember { mutableStateOf(false) }
    val active = state.query.filters.activeCount
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
            // Shows only when there's something in it (planning/DESIGN.md §5).
            if (state.importCount > 0) {
                AssistChip(
                    onClick = actions.onImports,
                    label = { Text(stringResource(R.string.library_imports_count, state.importCount)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_inbox), contentDescription = null, modifier = Modifier.size(18.dp)) },
                )
            }
            FilterChip(
                selected = active > 0,
                onClick = onShowFilters,
                label = { Text(if (active > 0) stringResource(R.string.library_filters_count, active) else stringResource(R.string.library_filters)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_filter_list), contentDescription = null, modifier = Modifier.size(18.dp)) },
            )
            Box {
                FilterChip(
                    selected = false,
                    onClick = { sortMenu = true },
                    label = { Text(sortLabel(state.query.sort)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_sort), contentDescription = null, modifier = Modifier.size(18.dp)) },
                )
                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                    LibrarySort.entries.forEach { sort ->
                        DropdownMenuItem(
                            text = { Text(sortLabel(sort)) },
                            trailingIcon = { if (sort == state.query.sort) Icon(painterResource(R.drawable.ic_check), contentDescription = null) },
                            onClick = {
                                sortMenu = false
                                actions.onSort(sort)
                            },
                        )
                    }
                }
            }
        }
        IconButton(onClick = actions.onToggleLayout) {
            val grid = state.layout == LibraryLayout.GRID
            Icon(
                painterResource(if (grid) R.drawable.ic_view_list else R.drawable.ic_grid_view),
                contentDescription = stringResource(if (grid) R.string.library_show_list else R.string.library_show_grid),
            )
        }
    }
}

@Composable
fun sortLabel(sort: LibrarySort): String = stringResource(
    when (sort) {
        LibrarySort.RECENTLY_ADDED -> R.string.sort_recently_added
        LibrarySort.RECENTLY_COOKED -> R.string.sort_recently_cooked
        LibrarySort.TITLE -> R.string.sort_title
    },
)

@Composable
private fun RecipeList(recipes: List<RecipeSummary>, onOpen: (String) -> Unit, selectedId: String?) {
    LazyColumn(
        contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 4.dp, bottom = FAB_CLEARANCE),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(recipes, key = { it.id }) { recipe ->
            RecipeRow(recipe, selected = recipe.id == selectedId, onClick = { onOpen(recipe.id) }, modifier = Modifier.animateItem())
        }
    }
}

@Composable
private fun RecipeRow(recipe: RecipeSummary, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    // Not secondaryContainer: the origin badge uses it and would vanish on a selected row.
    val container = if (selected) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .heightIn(min = 72.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(container)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(8.dp),
    ) {
        CoverImage(recipe.coverImagePath, Modifier.size(64.dp), corner = 10.dp, iconSize = 24.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                recipe.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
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

@Composable
private fun RecipeGrid(recipes: List<RecipeSummary>, onOpen: (String) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 160.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = FAB_CLEARANCE),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(recipes, key = { it.id }) { recipe ->
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.animateItem().clickable(role = Role.Button) { onOpen(recipe.id) },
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
                }
                Text(
                    recipe.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OriginBadge(recipe.origin, recipe.sourcePlatform, Modifier.weight(1f, fill = false))
                    recipe.totalMin?.let { TimeLabel(it) }
                }
            }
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
