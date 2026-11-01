package app.forkbook.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.model.LibraryFilters
import app.forkbook.core.model.Origin
import app.forkbook.core.model.Tag
import app.forkbook.ui.format.Formats
import app.forkbook.ui.recipe.originLabel

/** Library filters (LIB-5). Nutrition filters join in Phase 2, once recipes have nutrition. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryFilterSheet(
    filters: LibraryFilters,
    cuisines: List<String>,
    tags: List<Tag>,
    onChange: (LibraryFilters) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        LibraryFilters(filters, cuisines, tags, onChange)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryFilters(filters: LibraryFilters, cuisines: List<String>, tags: List<Tag>, onChange: (LibraryFilters) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(bottom = 24.dp)
            .navigationBarsPadding(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                stringResource(R.string.library_filters),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (filters.activeCount > 0) {
                TextButton(onClick = { onChange(LibraryFilters()) }) { Text(stringResource(R.string.filter_reset)) }
            }
        }

        Section(stringResource(R.string.filter_section_show)) {
            FilterChip(
                selected = filters.favoritesOnly,
                onClick = { onChange(filters.copy(favoritesOnly = !filters.favoritesOnly)) },
                label = { Text(stringResource(R.string.filter_favorites)) },
            )
            FilterChip(
                selected = filters.neverCooked,
                onClick = { onChange(filters.copy(neverCooked = !filters.neverCooked)) },
                label = { Text(stringResource(R.string.filter_never_cooked)) },
            )
        }

        Section(stringResource(R.string.filter_section_time)) {
            TIME_LIMITS.forEach { minutes ->
                FilterChip(
                    selected = filters.maxTotalMin == minutes,
                    onClick = { onChange(filters.copy(maxTotalMin = if (filters.maxTotalMin == minutes) null else minutes)) },
                    label = { Text(stringResource(R.string.filter_time_at_most, Formats.duration(minutes, locale))) },
                )
            }
        }

        Section(stringResource(R.string.filter_section_origin)) {
            Origin.entries.forEach { origin ->
                val selected = origin in filters.origins
                FilterChip(
                    selected = selected,
                    onClick = { onChange(filters.copy(origins = if (selected) filters.origins - origin else filters.origins + origin)) },
                    label = { Text(originLabel(origin, platform = null)) },
                )
            }
        }

        if (cuisines.isNotEmpty()) {
            Section(stringResource(R.string.filter_section_cuisine)) {
                cuisines.forEach { cuisine ->
                    val selected = filters.cuisine.equals(cuisine, ignoreCase = true)
                    FilterChip(
                        selected = selected,
                        onClick = { onChange(filters.copy(cuisine = if (selected) null else cuisine)) },
                        label = { Text(cuisine) },
                    )
                }
            }
        }

        if (tags.isNotEmpty()) {
            Section(stringResource(R.string.filter_section_tags)) {
                tags.forEach { tag ->
                    val selected = tag.id in filters.tagIds
                    FilterChip(
                        selected = selected,
                        onClick = { onChange(filters.copy(tagIds = if (selected) filters.tagIds - tag.id else filters.tagIds + tag.id)) },
                        label = { Text(tag.name) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Section(title: String, chips: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
    }
}

private val TIME_LIMITS = listOf(15, 30, 60)
