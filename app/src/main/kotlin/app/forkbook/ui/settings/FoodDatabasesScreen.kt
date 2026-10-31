package app.forkbook.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.R

data class FoodDatabasesActions(
    val onBack: () -> Unit = {},
    val onUsdaOnline: (Boolean) -> Unit = {},
    val onOpenFoodFacts: (Boolean) -> Unit = {},
    val onUsdaKey: (String?) -> Unit = {},
    val onYoutubeKey: (String?) -> Unit = {},
    val onTestUsdaKey: () -> Unit = {},
)

@Composable
fun FoodDatabasesRoute(onBack: () -> Unit, viewModel: FoodDatabasesViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    FoodDatabasesScreen(
        state = state,
        actions = FoodDatabasesActions(
            onBack = onBack,
            onUsdaOnline = { viewModel.setUsdaOnline(it) },
            onOpenFoodFacts = { viewModel.setOpenFoodFacts(it) },
            onUsdaKey = { viewModel.setUsdaKey(it) },
            onYoutubeKey = { viewModel.setYoutubeKey(it) },
            onTestUsdaKey = { viewModel.testUsdaKey() },
        ),
    )
}

/** Settings › Food databases (SET-4). The bundled foods need nothing; everything here is optional. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoodDatabasesScreen(state: FoodDatabasesUiState, actions: FoodDatabasesActions) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_food_databases)) },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.action_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = MAX_WIDTH).fillMaxWidth().padding(bottom = 24.dp)) {
                Item(stringResource(R.string.settings_food_offline), stringResource(R.string.settings_food_offline_body))
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                SwitchItem(
                    stringResource(R.string.settings_usda_online),
                    stringResource(R.string.settings_usda_online_body),
                    state.settings.usdaOnline,
                    actions.onUsdaOnline,
                )
                KeyItem(
                    title = stringResource(R.string.settings_usda_key),
                    body = stringResource(R.string.settings_usda_key_body),
                    ending = state.usdaKeyEnding,
                    onKey = actions.onUsdaKey,
                    test = state.usdaTest,
                    onTest = actions.onTestUsdaKey,
                )
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                SwitchItem(
                    stringResource(R.string.settings_off),
                    stringResource(R.string.settings_off_body),
                    state.settings.openFoodFacts,
                    actions.onOpenFoodFacts,
                )
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                KeyItem(
                    title = stringResource(R.string.settings_youtube_key),
                    body = stringResource(R.string.settings_youtube_key_body),
                    ending = state.youtubeKeyEnding,
                    onKey = actions.onYoutubeKey,
                )
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Text(
                    stringResource(R.string.settings_key_privacy),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    }
}

/** A saved key shows only its last characters. [onTest] is for services that can check one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeyItem(
    title: String,
    body: String,
    ending: String?,
    onKey: (String?) -> Unit,
    test: KeyTest = KeyTest.NONE,
    onTest: (() -> Unit)? = null,
) {
    var entering by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            if (ending != null) stringResource(R.string.settings_key_saved, ending) else stringResource(R.string.settings_key_none),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { entering = true }) {
                Text(stringResource(if (ending != null) R.string.settings_key_replace else R.string.settings_key_add))
            }
            if (ending != null) {
                if (onTest != null) {
                    TextButton(onClick = onTest, enabled = test != KeyTest.TESTING) { Text(stringResource(R.string.settings_key_test)) }
                }
                TextButton(onClick = { onKey(null) }) { Text(stringResource(R.string.settings_key_remove)) }
            }
        }
        testMessage(test)?.let { (text, isProblem) ->
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isProblem) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (entering) {
        KeyDialog(
            title = title,
            onSave = {
                entering = false
                onKey(it)
            },
            onDismiss = { entering = false },
        )
    }
}

@Composable
private fun testMessage(test: KeyTest): Pair<String, Boolean>? = when (test) {
    KeyTest.NONE -> null
    KeyTest.TESTING -> stringResource(R.string.settings_key_testing) to false
    KeyTest.OK -> stringResource(R.string.settings_key_ok) to false
    KeyTest.REJECTED -> stringResource(R.string.settings_key_rejected) to true
    KeyTest.FAILED -> stringResource(R.string.settings_key_test_failed) to true
}

/**
 * Key entry: masked, and FLAG_SECURE on the dialog's own window, so it can't be screenshotted or recorded.
 * The text is in plain `remember`, never saved state, so it stays out of the activity's saved bundle.
 */
@Composable
private fun KeyDialog(title: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var key by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = key,
                onValueChange = { key = it },
                label = { Text(stringResource(R.string.settings_key_field)) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { onSave(key) }, enabled = key.isNotBlank()) { Text(stringResource(R.string.settings_key_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_key_cancel)) } },
    )
}

private val MAX_WIDTH = 720.dp
