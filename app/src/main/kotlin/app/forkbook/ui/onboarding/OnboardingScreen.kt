package app.forkbook.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.R
import app.forkbook.core.model.EnergyUnit
import app.forkbook.core.model.UnitSystem
import app.forkbook.ui.backup.BackupDialog
import app.forkbook.ui.backup.BackupDialogs
import app.forkbook.ui.backup.BackupEvent
import app.forkbook.ui.backup.BackupViewModel
import app.forkbook.ui.backup.RecreateForLanguage
import app.forkbook.ui.settings.MAX_FORM_WIDTH
import app.forkbook.ui.settings.UnitsChoice

@Composable
fun OnboardingRoute(
    onFinished: () -> Unit,
    onSetUpAi: () -> Unit = {},
    onBackup: () -> Unit = {},
    viewModel: OnboardingViewModel = hiltViewModel(),
    backup: BackupViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val backupState by backup.state.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) { viewModel.finished.collect { onFinished() } }
    // Moving phones: restore a backup instead of answering the question, as in Forkcast.
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { backup.onEvent(BackupEvent.Open(it)) } }
    var restoring by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(backupState.dialog) {
        val dialog = backupState.dialog
        if (dialog is BackupDialog.Done) restoring = true
        if (dialog == null && restoring) {
            restoring = false
            viewModel.restored()
        }
    }
    OnboardingScreen(
        state = state,
        onNext = viewModel::next,
        onBack = viewModel::back,
        onUnits = viewModel::chooseUnits,
        onEnergy = viewModel::chooseEnergy,
        onFinish = { viewModel.finish() },
        onNotificationsAsked = { viewModel.notificationsAsked() },
        onSetUpAi = onSetUpAi,
        onBackup = onBackup,
        // ".forkbook" has no registered type, so the picker shows every file.
        onRestore = { pick.launch(arrayOf("*/*")) },
    )
    backupState.dialog?.let { BackupDialogs(it, backup::onEvent, newPhone = true) }
    RecreateForLanguage(backupState.recreateForLanguage, backup::onEvent)
}

/** First run, Forkcast's layout: a progress bar, one question at a time, and one big button. Forkbook asks only for units. */
@Composable
fun OnboardingScreen(
    state: OnboardingUiState,
    onNext: () -> Unit,
    onBack: () -> Unit,
    onUnits: (UnitSystem) -> Unit,
    onFinish: () -> Unit,
    onEnergy: (EnergyUnit) -> Unit = {},
    onNotificationsAsked: () -> Unit = {},
    onSetUpAi: () -> Unit = {},
    onBackup: () -> Unit = {},
    /** Null hides "Restore a backup" (tests, previews). */
    onRestore: (() -> Unit)? = null,
) {
    val canGoBack = state.stepIndex > 0
    BackHandler(enabled = canGoBack, onBack = onBack)
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.statusBarsPadding().navigationBarsPadding(),
        ) {
            Column(Modifier.widthIn(max = MAX_FORM_WIDTH).fillMaxWidth().weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                    if (canGoBack) {
                        IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.action_back)) }
                    } else {
                        Spacer(Modifier.size(48.dp))
                    }
                    val progressLabel = stringResource(R.string.onboarding_step_of, state.stepIndex + 1, state.stepCount)
                    LinearProgressIndicator(
                        progress = { (state.stepIndex + 1f) / state.stepCount },
                        modifier = Modifier.weight(1f).padding(end = 16.dp).semantics { contentDescription = progressLabel },
                    )
                }
                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    when (state.step) {
                        OnboardingStep.WELCOME -> {
                            Welcome()
                            if (state.restoreIncomplete) {
                                Text(stringResource(R.string.onb_restore_incomplete), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        OnboardingStep.UNITS -> {
                            Title(stringResource(R.string.onb_units_title), stringResource(R.string.onb_units_body))
                            UnitsChoice(state.units, state.energy, onUnits, onEnergy)
                        }
                        OnboardingStep.EXTRAS -> OnboardingExtras(state.aiReady, state.backupReady, onSetUpAi, onBackup, onNotificationsAsked)
                    }
                }
                Button(
                    onClick = if (state.isLast) onFinish else onNext,
                    modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 56.dp),
                ) { Text(stringResource(if (state.step == OnboardingStep.WELCOME) R.string.onb_welcome_start else R.string.action_continue)) }
                if (state.step == OnboardingStep.WELCOME && onRestore != null) {
                    TextButton(
                        onClick = onRestore,
                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp).heightIn(min = 48.dp),
                    ) { Text(stringResource(R.string.onb_restore), textAlign = TextAlign.Center) }
                }
            }
        }
    }
}

@Composable
private fun Title(text: String, body: String? = null) {
    Text(text, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
    body?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
}

/** What Forkbook does, in two lines, and that it stays on the phone. */
@Composable
private fun Welcome() {
    // The app icon, layered the way the launcher shows it.
    Box(Modifier.size(96.dp).clip(RoundedCornerShape(28.dp))) {
        Image(painterResource(R.drawable.ic_launcher_background), contentDescription = null, modifier = Modifier.fillMaxSize())
        Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.fillMaxSize())
    }
    Title(stringResource(R.string.onb_welcome_title), stringResource(R.string.onb_welcome_body))
    Text(stringResource(R.string.onb_welcome_private), style = MaterialTheme.typography.bodyLarge)
    Text(stringResource(R.string.not_medical_advice), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
