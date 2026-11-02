package app.forkbook.ui.ask

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.R
import app.forkbook.core.domain.ask.AskParser
import app.forkbook.core.domain.ask.aim
import app.forkbook.ui.ai.AiConsentPage
import app.forkbook.ui.ai.AiOptionalPage
import app.forkbook.ui.common.keyboardAware

@Composable
fun WriteRecipeRoute(onBack: () -> Unit, onQueued: () -> Unit, onSetUpAi: () -> Unit, viewModel: WriteRecipeViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) { viewModel.event.collect { if (it == WriteEvent.Queued) onQueued() } }
    val language = LocalConfiguration.current.locales[0].toLanguageTag()
    WriteRecipeScreen(
        state,
        WriteActions(
            onText = viewModel::setText,
            onWrite = { viewModel.write(language) },
            onBack = onBack,
            onSetUpAi = onSetUpAi,
            onTurnOnAi = { viewModel.turnOnAi() },
            onAllowAi = viewModel::allowAi,
        ),
    )
}

data class WriteActions(
    val onText: (String) -> Unit = {},
    val onWrite: () -> Unit = {},
    val onBack: () -> Unit = {},
    val onSetUpAi: () -> Unit = {},
    val onTurnOnAi: () -> Unit = {},
    val onAllowAi: () -> Unit = {},
)

/**
 * "Write it with AI" (DSC-4), Forkcast's Describe (`PhotoMealScreen.kt`): a focused field with examples in its hint,
 * the targets it understood, one button, and where the answer comes from. Without AI, Forkcast's explainer instead;
 * before the first request to a service, its permission page.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WriteRecipeScreen(state: WriteUiState, actions: WriteActions) {
    // Nothing until it's known whether an AI can write (Forkcast's photo screen).
    if (!state.loaded) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        return
    }
    if (!state.aiReady) {
        AiOptionalPage(off = !state.aiEnabled, onSetUp = actions.onSetUpAi, onTurnOn = actions.onTurnOnAi, onNotNow = actions.onBack)
        return
    }
    state.askPermission?.let { p ->
        AiConsentPage(p.provider, p.baseUrl, onAllow = actions.onAllowAi, onNotNow = actions.onBack)
        return
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.write_title)) },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) { Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.action_back)) }
                },
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding).keyboardAware(padding).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier
                    .widthIn(max = MAX_WIDTH)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            ) {
                // Held here so fast typing never waits for the view model's combined flow (Forkcast's Describe).
                var text by rememberSaveable { mutableStateOf(state.text) }
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { focus.requestFocus() }
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it.take(WriteUiState.MAX_TEXT)
                        actions.onText(text)
                    },
                    label = { Text(stringResource(R.string.write_field)) },
                    placeholder = { Text(stringResource(R.string.write_hint)) },
                    supportingText = aimText(remember(text, state.words) { AskParser.parse(text, state.words).aim })?.let { aim -> { Text(aim) } },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                Button(onClick = actions.onWrite, enabled = state.canWrite, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                    Text(stringResource(R.string.write_action))
                }
                Text(stringResource(R.string.write_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private val MAX_WIDTH = 640.dp
