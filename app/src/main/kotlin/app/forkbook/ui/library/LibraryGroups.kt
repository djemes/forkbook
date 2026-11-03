package app.forkbook.ui.library

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.model.CuisineGroup
import app.forkbook.core.model.LibraryGrouping
import app.forkbook.core.model.RecipeGroups
import app.forkbook.core.model.RecipeSummary
import app.forkbook.core.model.TypeGroup
import java.text.Collator
import java.text.NumberFormat

/** One headed part of the Library when it's grouped (LIB-12). */
internal data class GroupSection(val key: String, val title: String, val recipes: List<RecipeSummary>)

/**
 * The Library in groups, each in the user's sort: types in their own order, cuisines A to Z in the app's language,
 * Other last either way. Empty groups never show. Null when not grouped.
 */
@Composable
internal fun groupSections(recipes: List<RecipeSummary>, groups: Map<String, RecipeGroups>, grouping: LibraryGrouping): List<GroupSection>? {
    if (grouping == LibraryGrouping.NONE) return null
    val resources = LocalContext.current.resources
    val locale = LocalConfiguration.current.locales[0]
    return remember(recipes, groups, grouping, locale) {
        val of = { r: RecipeSummary -> groups[r.id] ?: RecipeGroups() }
        when (grouping) {
            LibraryGrouping.CUISINE -> {
                val collator = Collator.getInstance(locale)
                recipes.groupBy { of(it).cuisine }.entries
                    .sortedWith(compareBy<Map.Entry<CuisineGroup, List<RecipeSummary>>> { it.key == CuisineGroup.OTHER }.thenBy(collator) { resources.getString(cuisineName(it.key)) })
                    .map { (g, list) -> GroupSection("cuisine-${g.id}", resources.getString(cuisineName(g)), list) }
            }
            else -> recipes.groupBy { of(it).type }.entries
                .sortedBy { it.key.ordinal }
                .map { (g, list) -> GroupSection("type-${g.id}", resources.getString(typeName(g)), list) }
        }
    }
}

/** A group's heading with its count on the right, like the meal headings on Forkcast's Today. */
@Composable
internal fun GroupHeading(section: GroupSection, modifier: Modifier = Modifier) {
    val locale = LocalConfiguration.current.locales[0]
    val count = section.recipes.size
    val spoken = stringResource(R.string.group_heading_description, section.title, pluralStringResource(R.plurals.library_group_count, count, count))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clearAndSetSemantics {
                heading()
                contentDescription = spoken
            },
    ) {
        Text(section.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
        Text(
            NumberFormat.getIntegerInstance(locale).format(count),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

@StringRes
fun groupingLabel(grouping: LibraryGrouping): Int = when (grouping) {
    LibraryGrouping.NONE -> R.string.group_by_none
    LibraryGrouping.CUISINE -> R.string.group_by_cuisine
    LibraryGrouping.TYPE -> R.string.group_by_type
}

@StringRes
fun cuisineName(group: CuisineGroup): Int = when (group) {
    CuisineGroup.BRAZILIAN -> R.string.group_cuisine_brazilian
    CuisineGroup.PORTUGUESE -> R.string.group_cuisine_portuguese
    CuisineGroup.ITALIAN -> R.string.group_cuisine_italian
    CuisineGroup.FRENCH -> R.string.group_cuisine_french
    CuisineGroup.SPANISH -> R.string.group_cuisine_spanish
    CuisineGroup.MEDITERRANEAN -> R.string.group_cuisine_mediterranean
    CuisineGroup.MIDDLE_EASTERN -> R.string.group_cuisine_middle_eastern
    CuisineGroup.INDIAN -> R.string.group_cuisine_indian
    CuisineGroup.ASIAN -> R.string.group_cuisine_asian
    CuisineGroup.MEXICAN -> R.string.group_cuisine_mexican
    CuisineGroup.LATIN_AMERICAN -> R.string.group_cuisine_latin_american
    CuisineGroup.AMERICAN -> R.string.group_cuisine_american
    CuisineGroup.OTHER -> R.string.group_cuisine_other
}

@StringRes
fun typeName(group: TypeGroup): Int = when (group) {
    TypeGroup.BREAKFAST -> R.string.group_type_breakfast
    TypeGroup.MAINS -> R.string.group_type_mains
    TypeGroup.SOUPS -> R.string.group_type_soups
    TypeGroup.SALADS -> R.string.group_type_salads
    TypeGroup.SIDES -> R.string.group_type_sides
    TypeGroup.SNACKS -> R.string.group_type_snacks
    TypeGroup.DESSERTS -> R.string.group_type_desserts
    TypeGroup.BREAD -> R.string.group_type_bread
    TypeGroup.DRINKS -> R.string.group_type_drinks
    TypeGroup.SAUCES -> R.string.group_type_sauces
    TypeGroup.OTHER -> R.string.group_type_other
}

/** Cuisines A to Z in the app's language, Other last: for Filters and Change group. */
@Composable
internal fun sortedCuisines(groups: Collection<CuisineGroup>): List<CuisineGroup> {
    val resources = LocalContext.current.resources
    val locale = LocalConfiguration.current.locales[0]
    return remember(groups, locale) {
        val collator = Collator.getInstance(locale)
        groups.sortedWith(compareBy<CuisineGroup> { it == CuisineGroup.OTHER }.thenBy(collator) { resources.getString(cuisineName(it)) })
    }
}
