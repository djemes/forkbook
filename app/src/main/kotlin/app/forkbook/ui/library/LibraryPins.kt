package app.forkbook.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.model.RecipeSummary
import app.forkbook.ui.recipe.CoverImage

// Pin to top in the Library's rows (LIB-13).

/** The small pin on a search result: search ignores pins, but still says which recipes are pinned (LIB-13). */
@Composable
internal fun PinMark(modifier: Modifier = Modifier) {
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
internal fun PinnedReorderRow(recipe: RecipeSummary, dragging: Boolean, handle: Modifier, actions: LibraryActions) {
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
