package app.forkbook.ui.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.forkbook.R

/**
 * What a path that needs AI shows while no AI service can answer (Forkcast's AiOptional): a short, calm
 * explainer instead of an error. [off]: AI was turned off on purpose, so the offer is "Turn on"
 * rather than the setup guide. "Not now" leaves without asking again later.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiOptionalPage(off: Boolean, onSetUp: () -> Unit, onTurnOn: () -> Unit, onNotNow: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onNotNow) { Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.action_back)) }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .navigationBarsPadding(),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 8.dp),
            ) {
                AiOptionalBody(off)
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(16.dp)) {
                Button(onClick = if (off) onTurnOn else onSetUp, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                    Text(stringResource(if (off) R.string.ai_off_turn_on else R.string.ai_optional_set_up))
                }
                OutlinedButton(onClick = onNotNow, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.ai_optional_not_now))
                }
            }
        }
    }
}

/** Forkcast's AiOptional inside a sheet that needs AI (Ideas, Adapt, matching): what AI would do, and the one way on. */
@Composable
fun AiOptionalInSheet(off: Boolean, onSetUp: () -> Unit, onTurnOn: () -> Unit, onNotNow: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(horizontal = 8.dp)) {
        AiOptionalBody(off)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 16.dp)) {
        Button(onClick = if (off) onTurnOn else onSetUp, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text(stringResource(if (off) R.string.ai_off_turn_on else R.string.ai_optional_set_up))
        }
        OutlinedButton(onClick = onNotNow, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.ai_optional_not_now))
        }
    }
}

/** The explainer's words, for the page and for a sheet that needs AI (the Ideas sheet). */
@Composable
fun AiOptionalBody(off: Boolean) {
    Icon(
        painterResource(R.drawable.ic_auto_awesome),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(48.dp),
    )
    Text(
        stringResource(if (off) R.string.ai_off_title else R.string.ai_optional_title),
        style = MaterialTheme.typography.headlineSmall,
        modifier = Modifier.semantics { heading() },
    )
    if (off) {
        Text(stringResource(R.string.ai_off_body), style = MaterialTheme.typography.bodyLarge)
    } else {
        Text(stringResource(R.string.ai_optional_body), style = MaterialTheme.typography.bodyLarge)
        Text(stringResource(R.string.ai_optional_needs), style = MaterialTheme.typography.bodyLarge)
    }
    Text(
        stringResource(R.string.ai_optional_without),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
