package app.forkbook.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxDefaults
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.forkbook.R

/**
 * Swipe a row left to delete, with Undo (LIB-10, SHOP-2), as Forkcast's entries. [label] names the delete for TalkBack.
 * Remembered, not saved like the usual state: a restored row comes back under the same key, and a saved state would
 * bring it back already swiped away.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwipeToDelete(label: String, enabled: Boolean, onDelete: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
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
                    // Only while the row moves: under a row at rest its color showed as hairlines at the rounded corners.
                    .graphicsLayer { alpha = if (dismiss.dismissDirection == SwipeToDismissBoxValue.Settled) 0f else 1f }
                    .background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(12.dp))
                    .padding(end = 16.dp),
            ) {
                Icon(painterResource(R.drawable.ic_delete), label, tint = MaterialTheme.colorScheme.onErrorContainer)
            }
        },
        content = content,
    )
}
