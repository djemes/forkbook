package app.forkbook.ui.ask

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.network.ai.RecipeIdea
import app.forkbook.ui.ai.AiOptionalBody
import app.forkbook.ui.ai.aiErrorMessage
import app.forkbook.ui.format.Formats
import app.forkbook.ui.help.HelpEntry
import app.forkbook.ui.help.HelpLink
import app.forkbook.ui.help.HelpLinks
import app.forkbook.ui.imports.AiReviewBadge

/** What the Ideas sheet can do; the route turns these into view model calls and navigation. */
data class IdeasActions(
    val onWrite: (RecipeIdea) -> Unit = {},
    val onFind: (RecipeIdea) -> Unit = {},
    val onRetry: () -> Unit = {},
    val onSetUpAi: () -> Unit = {},
    val onTurnOnAi: () -> Unit = {},
    val onDismiss: () -> Unit = {},
)

/**
 * "Get ideas" (DSC-3), in the style of Forkcast's budget sheet (`TodayBudgetSheet.kt`): the title, a small line on what
 * it's for and aimed at, then the ideas, each with its two next steps. No numbers of the AI's own (rule 2).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IdeasSheet(state: IdeasUiState, actions: IdeasActions) {
    ModalBottomSheet(onDismissRequest = actions.onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        IdeasContent(state, actions)
    }
}

@Composable
fun IdeasContent(state: IdeasUiState, actions: IdeasActions) {
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
    ) {
        val phase = state.phase
        if (phase is IdeasPhase.NotReady) {
            NotReady(phase.off, actions)
            return@Column
        }
        Text(stringResource(R.string.ideas_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        Text(stringResource(R.string.ideas_for, state.request), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        AimLine(state.aim)
        when (phase) {
            is IdeasPhase.Asking -> Asking(phase.service)
            is IdeasPhase.Ready -> Ideas(phase, actions)
            is IdeasPhase.Failed -> Failed(phase, actions.onRetry)
            is IdeasPhase.NotReady -> Unit
        }
    }
}

@Composable
private fun Asking(service: String?) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(vertical = 16.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    ) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(
            stringResource(R.string.ideas_asking, service ?: stringResource(R.string.imports_the_ai)),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun Ideas(phase: IdeasPhase.Ready, actions: IdeasActions) {
    Row(Modifier.padding(top = 12.dp, bottom = 2.dp)) {
        Text(
            stringResource(R.string.ideas_by, phase.service ?: stringResource(R.string.imports_the_ai)),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        AiReviewBadge()
    }
    phase.ideas.forEachIndexed { i, idea ->
        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        IdeaRow(idea, actions)
    }
    Text(
        stringResource(R.string.ideas_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
    HelpLink(HelpEntry.AI_IDEAS)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IdeaRow(idea: RecipeIdea, actions: IdeasActions) {
    val locale = LocalConfiguration.current.locales[0]
    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(idea.name, style = MaterialTheme.typography.titleMedium)
        idea.why?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        val about = idea.minutes?.let { stringResource(R.string.ideas_about, Formats.duration(it, locale)) }
        listOfNotNull(idea.cuisine, about).takeIf { it.isNotEmpty() }?.let {
            Text(it.joinToString(stringResource(R.string.aim_separator)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            FilledTonalButton(onClick = { actions.onWrite(idea) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.ideas_write)) }
            TextButton(onClick = { actions.onFind(idea) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.ideas_find)) }
        }
    }
}

/** Forkcast's failed status card, small: what happened in the service's words, Retry, and its Help. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Failed(phase: IdeasPhase.Failed, onRetry: () -> Unit) {
    val res = LocalResources.current
    val colors = MaterialTheme.colorScheme
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .background(colors.errorContainer, RoundedCornerShape(20.dp))
            .padding(16.dp)
            .semantics(mergeDescendants = false) { liveRegion = LiveRegionMode.Polite },
    ) {
        Text(stringResource(R.string.ideas_failed), style = MaterialTheme.typography.titleMedium, color = colors.onErrorContainer, modifier = Modifier.semantics { heading() })
        Text(
            res.aiErrorMessage(phase.error, phase.service ?: stringResource(R.string.ai_name_unknown)),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onErrorContainer,
        )
        Button(onClick = onRetry, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.imports_retry)) }
        HelpLink(phase.error?.let(HelpLinks::ai) ?: HelpEntry.AI_ODD_ANSWER, color = colors.onErrorContainer)
    }
}

/** Forkcast's AiOptional, in the sheet: what AI would do here, and the one way on. "Not now" closes. */
@Composable
private fun NotReady(off: Boolean, actions: IdeasActions) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(horizontal = 8.dp)) {
        AiOptionalBody(off)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 16.dp)) {
        Button(onClick = if (off) actions.onTurnOnAi else actions.onSetUpAi, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text(stringResource(if (off) R.string.ai_off_turn_on else R.string.ai_optional_set_up))
        }
        OutlinedButton(onClick = actions.onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.ai_optional_not_now))
        }
    }
}
