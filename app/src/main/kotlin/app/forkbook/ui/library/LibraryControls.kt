package app.forkbook.ui.library

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.model.LibraryFilters
import app.forkbook.core.model.LibraryGrouping
import app.forkbook.core.model.LibraryLayout
import app.forkbook.core.model.LibrarySort
import app.forkbook.core.model.NutritionFilters
import app.forkbook.core.model.Tag
import app.forkbook.ui.format.Formats
import app.forkbook.ui.recipe.originLabel
import app.forkbook.ui.recipe.ratingLabel

/**
 * One row of chips that scrolls sideways (8.7, owner): what's in use comes first (Imports when something waits, then the
 * Filters chip with each active filter as a removable chip, then Group by while grouped), then the rest. The layout
 * button stays put at the end.
 */
@Composable
internal fun ControlsRow(state: LibraryUiState, actions: LibraryActions, onShowFilters: () -> Unit) {
    val filters = state.query.filters
    val filtering = filters.activeCount > 0
    val grouped = state.query.grouping != LibraryGrouping.NONE
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(end = 4.dp, top = 4.dp, bottom = 4.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 8.dp),
        ) {
            // Shows only when there's something in it (planning/DESIGN.md §5).
            if (state.importCount > 0) {
                AssistChip(
                    onClick = actions.onImports,
                    label = { Text(stringResource(R.string.library_imports_count, state.importCount)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_inbox), contentDescription = null, modifier = Modifier.size(18.dp)) },
                )
            }
            if (filtering) {
                FiltersChip(filters, onShowFilters)
                ActiveFilterChips(filters, state.tags, actions.onFilters)
            }
            if (grouped) GroupChip(state, actions)
            SortChip(state, actions)
            if (!filtering) FiltersChip(filters, onShowFilters)
            if (!grouped) GroupChip(state, actions)
        }
        // The icon shows the layout in use (owner, 2026-11-13); the description says what a tap does.
        IconButton(onClick = actions.onToggleLayout) {
            val grid = state.layout == LibraryLayout.GRID
            Icon(
                painterResource(if (grid) R.drawable.ic_grid_view else R.drawable.ic_view_list),
                contentDescription = stringResource(if (grid) R.string.library_show_list else R.string.library_show_grid),
            )
        }
    }
}

@Composable
private fun FiltersChip(filters: LibraryFilters, onShowFilters: () -> Unit) {
    val active = filters.activeCount
    FilterChip(
        selected = active > 0,
        onClick = onShowFilters,
        label = { Text(if (active > 0) stringResource(R.string.library_filters_count, active) else stringResource(R.string.library_filters)) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_filter_list), contentDescription = null, modifier = Modifier.size(18.dp)) },
    )
}

/** Each filter in use, with × to take it off; nutrition limits count as one, as the sheet shows them together. */
@Composable
private fun ActiveFilterChips(filters: LibraryFilters, tags: List<Tag>, onChange: (LibraryFilters) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    if (filters.favoritesOnly) RemoveChip(stringResource(R.string.filter_favorites)) { onChange(filters.copy(favoritesOnly = false)) }
    if (filters.neverCooked) RemoveChip(stringResource(R.string.filter_never_cooked)) { onChange(filters.copy(neverCooked = false)) }
    filters.ratings.sorted().forEach { rating ->
        RemoveChip(stringResource(ratingLabel(rating))) { onChange(filters.copy(ratings = filters.ratings - rating)) }
    }
    filters.cuisine?.let { RemoveChip(stringResource(cuisineName(it))) { onChange(filters.copy(cuisine = null)) } }
    filters.type?.let { RemoveChip(stringResource(typeName(it))) { onChange(filters.copy(type = null)) } }
    filters.maxTotalMin?.let { minutes ->
        RemoveChip(stringResource(R.string.filter_time_at_most, Formats.duration(minutes, locale))) { onChange(filters.copy(maxTotalMin = null)) }
    }
    filters.origins.forEach { origin ->
        RemoveChip(originLabel(origin, platform = null)) { onChange(filters.copy(origins = filters.origins - origin)) }
    }
    filters.tagIds.forEach { id ->
        val name = tags.firstOrNull { it.id == id }?.name ?: return@forEach
        RemoveChip(name) { onChange(filters.copy(tagIds = filters.tagIds - id)) }
    }
    if (filters.nutrition.activeCount > 0) {
        RemoveChip(stringResource(R.string.filter_section_nutrition)) { onChange(filters.copy(nutrition = NutritionFilters())) }
    }
}

/** The Ask bar's chip: a tap anywhere takes it off. */
@Composable
private fun RemoveChip(label: String, onRemove: () -> Unit) {
    val remove = stringResource(R.string.ask_remove, label)
    InputChip(
        selected = true,
        onClick = onRemove,
        label = { Text(label) },
        trailingIcon = { Icon(painterResource(R.drawable.ic_close), contentDescription = null, modifier = Modifier.size(18.dp)) },
        modifier = Modifier.semantics { contentDescription = remove },
    )
}

@Composable
private fun SortChip(state: LibraryUiState, actions: LibraryActions) {
    var sortMenu by remember { mutableStateOf(false) }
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

/** "Group by" (LIB-12): the sort chip's twin, selected while the Library is grouped. */
@Composable
private fun GroupChip(state: LibraryUiState, actions: LibraryActions) {
    var groupMenu by remember { mutableStateOf(false) }
    Box {
        val grouping = state.query.grouping
        FilterChip(
            selected = grouping != LibraryGrouping.NONE,
            onClick = { groupMenu = true },
            label = { Text(stringResource(groupingLabel(grouping))) },
            leadingIcon = { Icon(painterResource(R.drawable.ic_category), contentDescription = null, modifier = Modifier.size(18.dp)) },
        )
        DropdownMenu(expanded = groupMenu, onDismissRequest = { groupMenu = false }) {
            LibraryGrouping.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(stringResource(groupingLabel(option))) },
                    trailingIcon = { if (option == grouping) Icon(painterResource(R.drawable.ic_check), contentDescription = null) },
                    onClick = {
                        groupMenu = false
                        actions.onGrouping(option)
                    },
                )
            }
        }
    }
}
