package app.forkbook.ui.recipe

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.model.Rating

/** "Loved it", "Liked it", "Not again" (LIB-9): one at most. A tap on the one picked takes it back. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RatingChips(rating: Rating?, onRate: (Rating?) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier) {
        Rating.entries.forEach { option ->
            FilterChip(
                selected = rating == option,
                onClick = { onRate(option.takeIf { it != rating }) },
                label = { Text(stringResource(ratingLabel(option))) },
            )
        }
    }
}

@StringRes
fun ratingLabel(rating: Rating): Int = when (rating) {
    Rating.LOVED -> R.string.rating_loved
    Rating.LIKED -> R.string.rating_liked
    Rating.NOT_AGAIN -> R.string.rating_not_again
}
