package app.forkbook.ui.plan

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.ui.settings.MAX_FORM_WIDTH

/** The plan's first use: the same three choices, one at a time in the first run's layout. Skip leaves the rest as it is. */
@Composable
fun PlanSetupScreen(state: PlanningUiState, actions: PlanningActions, onFinish: () -> Unit, onClose: () -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    BackHandler(enabled = step > 0) { step-- }
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.statusBarsPadding().navigationBarsPadding()) {
            Column(Modifier.widthIn(max = MAX_FORM_WIDTH).fillMaxWidth().weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                    IconButton(onClick = { if (step > 0) step-- else onClose() }) { Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.action_back)) }
                    val progress = stringResource(R.string.onboarding_step_of, step + 1, SETUP_STEPS)
                    LinearProgressIndicator(
                        progress = { (step + 1f) / SETUP_STEPS },
                        modifier = Modifier.weight(1f).semantics { contentDescription = progress },
                    )
                    TextButton(onClick = onFinish) { Text(stringResource(R.string.planning_skip)) }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (step) {
                        0 -> {
                            SetupTitle(R.string.planning_setup_meals, R.string.planning_setup_meals_body)
                            MealDays(state, actions, hint = false)
                        }
                        1 -> {
                            SetupTitle(R.string.planning_setup_fixed, R.string.planning_fixed_hint)
                            FixedMeals(state, actions, hint = false)
                        }
                        else -> {
                            SetupTitle(R.string.planning_setup_budget, R.string.planning_budget_hint)
                            Budget(state, actions, hint = false)
                            Muted(stringResource(R.string.planning_setup_later), Modifier.padding(horizontal = 16.dp))
                            Muted(stringResource(R.string.not_medical_advice), Modifier.padding(horizontal = 16.dp))
                        }
                    }
                    Spacer(Modifier.heightIn(min = 8.dp))
                }
                Button(
                    onClick = { if (step < SETUP_STEPS - 1) step++ else onFinish() },
                    modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 56.dp),
                ) { Text(stringResource(R.string.action_continue)) }
            }
        }
    }
}

@Composable
private fun SetupTitle(title: Int, body: Int) {
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
        Text(stringResource(body), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private const val SETUP_STEPS = 3
