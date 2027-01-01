package app.forkbook.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.data.recipe.GroupChoices
import app.forkbook.core.domain.UnitConversions
import app.forkbook.core.model.EnergyUnit
import app.forkbook.core.model.LibraryFilters
import app.forkbook.core.model.NutritionFilters
import app.forkbook.core.model.Origin
import app.forkbook.core.model.Rating
import app.forkbook.core.model.Tag
import app.forkbook.ui.format.Formats
import app.forkbook.ui.nutrition.LocalEnergyUnit
import app.forkbook.ui.recipe.originLabel
import app.forkbook.ui.recipe.ratingLabel
import kotlin.math.abs

/** Library filters (LIB-5). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryFilterSheet(
    filters: LibraryFilters,
    groups: GroupChoices,
    tags: List<Tag>,
    onChange: (LibraryFilters) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        LibraryFilters(filters, groups, tags, onChange)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryFilters(filters: LibraryFilters, groups: GroupChoices, tags: List<Tag>, onChange: (LibraryFilters) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(bottom = 24.dp)
            .navigationBarsPadding()
            .imePadding(),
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

        Section(stringResource(R.string.rating_title)) {
            Rating.entries.forEach { rating ->
                val selected = rating in filters.ratings
                FilterChip(
                    selected = selected,
                    onClick = { onChange(filters.copy(ratings = if (selected) filters.ratings - rating else filters.ratings + rating)) },
                    label = { Text(stringResource(ratingLabel(rating))) },
                )
            }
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

        NutritionSection(filters.nutrition) { onChange(filters.copy(nutrition = it)) }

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

        // The Library's groups (LIB-12): only those its recipes are in, and the one picked even when it's empty now.
        val cuisines = sortedCuisines(groups.cuisines + listOfNotNull(filters.cuisine))
        if (cuisines.isNotEmpty()) {
            Section(stringResource(R.string.filter_section_cuisine)) {
                cuisines.forEach { cuisine ->
                    val selected = filters.cuisine == cuisine
                    FilterChip(
                        selected = selected,
                        onClick = { onChange(filters.copy(cuisine = if (selected) null else cuisine)) },
                        label = { Text(stringResource(cuisineName(cuisine))) },
                    )
                }
            }
        }
        val types = (groups.types + listOfNotNull(filters.type)).sortedBy { it.ordinal }
        if (types.isNotEmpty()) {
            Section(stringResource(R.string.filter_section_type)) {
                types.forEach { type ->
                    val selected = filters.type == type
                    FilterChip(
                        selected = selected,
                        onClick = { onChange(filters.copy(type = if (selected) null else type)) },
                        label = { Text(stringResource(typeName(type))) },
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

/** Per-serving limits, applied as they're typed. Recipes with no calculated nutrition never pass a limit. */
@Composable
private fun NutritionSection(filters: NutritionFilters, onChange: (NutritionFilters) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.filter_section_nutrition), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        // Typed in the unit the user reads; the filter itself is always in kcal.
        val kj = LocalEnergyUnit.current == EnergyUnit.KJ
        val shown: (Double?) -> Double? = { kcal -> if (kj) kcal?.let(UnitConversions::kcalToKj) else kcal }
        val stored: (Double?) -> Double? = { typed -> if (kj) typed?.let(UnitConversions::kjToKcal) else typed }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LimitField(stringResource(if (kj) R.string.filter_kj_min else R.string.filter_kcal_min), shown(filters.minKcalPerServing), Modifier.weight(1f)) {
                onChange(filters.copy(minKcalPerServing = stored(it)))
            }
            LimitField(stringResource(if (kj) R.string.filter_kj_max else R.string.filter_kcal_max), shown(filters.maxKcalPerServing), Modifier.weight(1f)) {
                onChange(filters.copy(maxKcalPerServing = stored(it)))
            }
        }
        LimitField(stringResource(R.string.filter_protein_min), filters.minProteinGPerServing, Modifier.fillMaxWidth()) { onChange(filters.copy(minProteinGPerServing = it)) }
        FilterChip(
            selected = filters.completeNutritionOnly,
            onClick = { onChange(filters.copy(completeNutritionOnly = !filters.completeNutritionOnly)) },
            label = { Text(stringResource(R.string.filter_complete_nutrition)) },
        )
        Text(stringResource(R.string.filter_nutrition_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A number or nothing. The text stays as typed, so "1." isn't rewritten mid-word; Reset still clears it. */
@Composable
private fun LimitField(label: String, value: Double?, modifier: Modifier, onValue: (Double?) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    var text by rememberSaveable { mutableStateOf(value?.let { Formats.editable(it, locale) }.orEmpty()) }
    LaunchedEffect(value) {
        val typed = Formats.parseNumber(text, locale)
        // A kJ limit comes back from kcal a hair off what was typed.
        val same = if (typed == null || value == null) typed == value else abs(typed - value) < ROUND_TRIP
        if (!same) text = value?.let { Formats.editable(it, locale) }.orEmpty()
    }
    OutlinedTextField(
        value = text,
        onValueChange = {
            text = it
            onValue(Formats.parseNumber(it, locale)?.takeIf { number -> number >= 0 })
        },
        label = { Text(label, maxLines = 1) },
        isError = text.isNotBlank() && Formats.parseNumber(text, locale)?.takeIf { it >= 0 } == null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
        modifier = modifier,
    )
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
private const val ROUND_TRIP = 0.001
