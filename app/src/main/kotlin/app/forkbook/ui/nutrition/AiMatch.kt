package app.forkbook.ui.nutrition

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.ui.ai.aiErrorMessage
import app.forkbook.ui.detail.AiMatchUi
import app.forkbook.ui.help.HelpEntry
import app.forkbook.ui.help.HelpLink
import app.forkbook.ui.help.HelpLinks

/** "Let AI match the rest" (NUT-9): while it asks, and when no service answered, in the panel where it was tapped. */
@Composable
internal fun AiMatch(state: AiMatchUi, onMatch: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }) {
        if (state.running) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(stringResource(R.string.nutrition_ai_asking), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Column
        }
        state.failure?.let { failure ->
            Text(
                LocalResources.current.aiErrorMessage(failure.error, failure.service ?: stringResource(R.string.ai_name_unknown)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
            HelpLink(failure.error?.let(HelpLinks::ai) ?: HelpEntry.AI_ODD_ANSWER)
        }
        OutlinedButton(onClick = onMatch, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(painterResource(R.drawable.ic_auto_awesome), contentDescription = null, modifier = Modifier.size(18.dp))
            Text(stringResource(R.string.nutrition_ai_match), modifier = Modifier.padding(start = 8.dp))
        }
        Text(stringResource(R.string.nutrition_ai_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
