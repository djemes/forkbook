package app.forkbook.ui.detail

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.RecipeSummary
import app.forkbook.ui.library.rowNutrition
import app.forkbook.ui.recipe.CoverImage
import app.forkbook.ui.recipe.originLabel

/**
 * "Versions" (LIB-17): the original and what was made from it, each with its numbers per serving, so the lighter one is
 * easy to tell. "Make a lighter version" is Adapt with Lighter picked (DSC-5).
 */
@Composable
internal fun Versions(recipe: Recipe, versions: List<RecipeSummary>, onOpen: (String) -> Unit, onLighter: () -> Unit) {
    Column {
        if (versions.isNotEmpty()) {
            SectionTitle(stringResource(R.string.recipe_versions))
            versions.forEach { VersionRow(it, isOriginal = it.id == recipe.parentRecipeId, onClick = { onOpen(it.id) }) }
        }
        TextButton(onClick = onLighter, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(painterResource(R.drawable.ic_auto_awesome), contentDescription = null)
            Text(stringResource(R.string.recipe_lighter_version), modifier = Modifier.padding(start = 8.dp))
        }
    }
}

@Composable
private fun VersionRow(version: RecipeSummary, isOriginal: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
    ) {
        CoverImage(version.coverImagePath, Modifier.size(48.dp), corner = 8.dp, iconSize = 24.dp)
        Column(Modifier.weight(1f)) {
            Text(version.title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            val kind = if (isOriginal) stringResource(R.string.recipe_version_original) else originLabel(version.origin, version.sourcePlatform)
            Text(
                listOfNotNull(kind, rowNutrition(version)).joinToString(stringResource(R.string.aim_separator)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
