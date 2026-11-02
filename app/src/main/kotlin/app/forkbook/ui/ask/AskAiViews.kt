package app.forkbook.ui.ask

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.RecipeAim
import app.forkbook.ui.format.Formats
import app.forkbook.ui.nutrition.amountText

/** What the Ask results offer beyond the Library (DSC-3, DSC-4): the request, and where its two AI paths go. */
data class AskAiOffer(val request: String, val onIdeas: () -> Unit, val onWrite: () -> Unit)

/**
 * Forkcast's "Describe it to AI" card in its search (`SearchScreen.kt`'s DescribeCard): on top of the results when the
 * Library has few matches. "Not finding it? The AI can suggest ideas for “…”, or write the recipe."
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AskAiCard(offer: AskAiOffer, modifier: Modifier = Modifier) {
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(20.dp))
            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
    ) {
        Text(
            stringResource(R.string.ask_ai_body, offer.request),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
        // Wraps at large text and in longer languages, so neither button squeezes.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp, androidx.compose.ui.Alignment.End), modifier = Modifier.fillMaxWidth()) {
            AskAiButton(R.drawable.ic_edit, R.string.ask_ai_write, offer.onWrite)
            AskAiButton(R.drawable.ic_auto_awesome, R.string.ask_ai_ideas, offer.onIdeas)
        }
    }
}

/** The same two paths at the end of a list that already has good matches, as Forkcast's button under its results. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AskAiButtons(offer: AskAiOffer, modifier: Modifier = Modifier) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = modifier.padding(top = 8.dp)) {
        AskAiButton(R.drawable.ic_auto_awesome, R.string.ask_ai_ideas, offer.onIdeas)
        AskAiButton(R.drawable.ic_edit, R.string.ask_ai_write, offer.onWrite)
    }
}

@Composable
private fun AskAiButton(icon: Int, label: Int, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) {
        Icon(painterResource(icon), contentDescription = null)
        Text(stringResource(label), modifier = Modifier.padding(start = 6.dp))
    }
}

/**
 * "Aimed at ≤ 650 kcal · ≥ 30 g protein a serving", in the Ask chips' words (DSC-3: ideas are described as aimed at
 * targets, never with numbers of their own). Null when the request has no targets and no time.
 */
@Composable
fun aimText(aim: RecipeAim?): String? {
    aim ?: return null
    val locale = LocalConfiguration.current.locales[0]
    val t = aim.targets
    val parts = listOfNotNull(
        t.kcalMax?.let { stringResource(R.string.ask_at_most, amountText(NutrientKey.ENERGY_KCAL, it)) },
        t.proteinMinG?.let { stringResource(R.string.ask_at_least_protein, amountText(NutrientKey.PROTEIN_G, it)) },
        t.carbsMaxG?.let { stringResource(R.string.ask_at_most_carbs, amountText(NutrientKey.CARBS_G, it)) },
        t.fatMaxG?.let { stringResource(R.string.ask_at_most_fat, amountText(NutrientKey.FAT_G, it)) },
    ).joinToString(stringResource(R.string.aim_separator))
    val time = aim.maxMinutes?.let { stringResource(R.string.ask_at_most, Formats.duration(it, locale)) }
    return when {
        parts.isNotEmpty() && time != null -> stringResource(R.string.aim_line_time, parts, time)
        parts.isNotEmpty() -> stringResource(R.string.aim_line, parts)
        time != null -> stringResource(R.string.aim_time, time)
        else -> null
    }
}

/** The aim line, small and quiet, under a title. */
@Composable
fun AimLine(aim: RecipeAim?, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    aimText(aim)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = color, modifier = modifier) }
}
