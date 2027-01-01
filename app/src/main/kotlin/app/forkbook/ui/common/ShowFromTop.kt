package app.forkbook.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

/**
 * A lazy list keeps its first row in place, so a card that arrives above it a moment later ("Your plan changed", "Time
 * for a backup") would sit out of sight until someone scrolled up. At the top, the list goes to the card. Call it before
 * the list: the request has to come before it measures.
 */
@Composable
fun ShowFromTop(card: Boolean, atTop: () -> Boolean, scrollToTop: () -> Unit) {
    val last = remember { Last(card) }
    if (card && !last.card && atTop()) scrollToTop()
    last.card = card
}

/** Not state: changing it mustn't compose again. */
private class Last(var card: Boolean)
