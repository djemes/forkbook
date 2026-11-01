package app.forkbook.ui.onboarding

import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.R
import app.forkbook.core.model.EnergyUnit
import app.forkbook.core.model.UnitSystem
import app.forkbook.ui.settings.MAX_FORM_WIDTH
import app.forkbook.ui.settings.UnitsChoice

@Composable
fun OnboardingRoute(onFinished: () -> Unit, onSetUpAi: () -> Unit = {}, viewModel: OnboardingViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) { viewModel.finished.collect { onFinished() } }
    OnboardingScreen(
        state = state,
        onNext = viewModel::next,
        onBack = viewModel::back,
        onUnits = viewModel::chooseUnits,
        onEnergy = viewModel::chooseEnergy,
        onFinish = { viewModel.finish() },
        onNotificationsAsked = { viewModel.notificationsAsked() },
        onSetUpAi = onSetUpAi,
    )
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
                        OnboardingStep.WELCOME -> Welcome()
                        OnboardingStep.UNITS -> {
                            Title(stringResource(R.string.onb_units_title), stringResource(R.string.onb_units_body))
                            UnitsChoice(state.units, state.energy, onUnits, onEnergy)
                        }
                        OnboardingStep.EXTRAS -> OnboardingExtras(state.aiReady, onSetUpAi, onNotificationsAsked)
                    }
                }
                Button(
                    onClick = if (state.isLast) onFinish else onNext,
                    modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 56.dp),
                ) { Text(stringResource(if (state.step == OnboardingStep.WELCOME) R.string.onb_welcome_start else R.string.action_continue)) }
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
