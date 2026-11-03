package app.forkbook.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.GuideLinks
import app.forkbook.R
import app.forkbook.core.network.FoodApiError
import app.forkbook.ui.common.AdvancedSection
import app.forkbook.ui.common.KeyGate
import app.forkbook.ui.common.LocalKeyGate
import app.forkbook.ui.common.SavedKeyField
import app.forkbook.ui.common.SecretText
import app.forkbook.ui.common.SecureWhile
import app.forkbook.ui.common.ToggleRow
import app.forkbook.ui.help.HelpLink
import app.forkbook.ui.help.HelpLinks
import kotlinx.coroutines.launch

data class FoodDatabasesActions(
    val onBack: () -> Unit = {},
    val onUsdaOnline: (Boolean) -> Unit = {},
    val onOpenFoodFacts: (Boolean) -> Unit = {},
    val onSaveUsdaKey: (String) -> Unit = {},
    val onSaveAnyway: () -> Unit = {},
    val onDismissCheck: () -> Unit = {},
    val onRemoveUsdaKey: () -> Unit = {},
    val onYoutubeKey: (String?) -> Unit = {},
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
            onSaveUsdaKey = { viewModel.saveUsdaKey(it) },
            onSaveAnyway = { viewModel.saveAnyway() },
            onDismissCheck = viewModel::dismissCheck,
            onRemoveUsdaKey = { viewModel.removeUsdaKey() },
            onYoutubeKey = { viewModel.setYoutubeKey(it) },
        ),
    )
}

/** Settings › Food databases (SET-4), Forkcast's screen. The bundled foods need nothing; everything here is optional. */
@Composable
fun FoodDatabasesScreen(state: FoodDatabasesUiState, actions: FoodDatabasesActions) {
    // One unlock shows every key on this screen.
    CompositionLocalProvider(LocalKeyGate provides remember { KeyGate() }) {
        SettingsScaffold(title = stringResource(R.string.settings_food_databases), onBack = actions.onBack) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(horizontal = 16.dp)) {
                Heading(R.string.settings_food_offline)
                Text(stringResource(R.string.settings_food_offline_body), style = MaterialTheme.typography.bodyMedium)

                Heading(R.string.fdb_usda_title, Modifier.padding(top = 16.dp))
                Text(stringResource(R.string.fdb_usda_body), style = MaterialTheme.typography.bodyMedium)
                ToggleRow(
                    stringResource(R.string.settings_usda_online),
                    stringResource(R.string.settings_usda_online_body),
                    state.settings.usdaOnline,
                    actions.onUsdaOnline,
                )
                Text(
                    stringResource(if (state.usdaKey != null) R.string.fdb_status_own else R.string.fdb_status_demo),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                UsdaKey(state.usdaKey, state.check, actions)

                Heading(R.string.fdb_off_title, Modifier.padding(top = 16.dp))
                Text(stringResource(R.string.fdb_off_body), style = MaterialTheme.typography.bodyMedium)
                ToggleRow(stringResource(R.string.settings_off), stringResource(R.string.settings_off_body), state.settings.openFoodFacts, actions.onOpenFoodFacts)
            }
            AdvancedSection(Modifier.padding(top = 8.dp)) {
                YoutubeKey(state.youtubeKey, actions.onYoutubeKey, Modifier.padding(horizontal = 16.dp))
            }
            Text(
                stringResource(R.string.settings_key_privacy),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}

@Composable
private fun Heading(title: Int, modifier: Modifier = Modifier) {
    Text(stringResource(title), style = MaterialTheme.typography.titleMedium, modifier = modifier.semantics { heading() })
}

/** A saved key shows read-only until "Replace key"; with no key the steps and the entry field show right away. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UsdaKey(savedKey: SecretText?, check: UsdaKeyCheck?, actions: FoodDatabasesActions) {
    val uri = LocalUriHandler.current
    var replacing by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(check) { if (check is UsdaKeyCheck.Saved) replacing = false }
    if (check == UsdaKeyCheck.Saved(checked = true) && savedKey != null) {
        Text(
            stringResource(R.string.fdb_key_works),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
    if (savedKey != null && !replacing) {
        SavedKeyField(stringResource(R.string.fdb_usda_key), savedKey)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { replacing = true }) { Text(stringResource(R.string.key_replace)) }
            TextButton(onClick = actions.onRemoveUsdaKey) { Text(stringResource(R.string.fdb_remove_key)) }
        }
        return
    }
    if (savedKey == null) {
        Text(stringResource(R.string.fdb_steps_title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
        listOf(R.string.fdb_step_1, R.string.fdb_step_2, R.string.fdb_step_3).forEachIndexed { i, step ->
            Row {
                Text("${i + 1}.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.widthIn(min = 24.dp))
                Column {
                    Text(stringResource(step), style = MaterialTheme.typography.bodyMedium)
                    if (i == 0) {
                        OutlinedButton(
                            onClick = { uri.openUri(GuideLinks.USDA_SIGNUP) },
                            modifier = Modifier.padding(top = 4.dp).heightIn(min = 48.dp),
                        ) { Text(stringResource(R.string.fdb_open_signup)) }
                    }
                }
            }
        }
    }
    KeyEntry(
        label = stringResource(if (savedKey != null) R.string.key_new else R.string.fdb_usda_key),
        onSave = actions.onSaveUsdaKey,
        onCancel = if (savedKey != null) (
            {
                replacing = false
                actions.onDismissCheck()
            }
            ) else null,
        saveLabel = stringResource(R.string.fdb_save_check),
        enabled = check != UsdaKeyCheck.Checking,
    )
    when (check) {
        UsdaKeyCheck.Checking -> Text(
            stringResource(R.string.fdb_checking),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        is UsdaKeyCheck.Failed -> UsdaCheckFailed(check, actions.onSaveAnyway)
        else -> Unit
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UsdaCheckFailed(check: UsdaKeyCheck.Failed, onSaveAnyway: () -> Unit) {
    val message = when (check.error) {
        is FoodApiError.InvalidKey -> R.string.fdb_err_key
        is FoodApiError.Offline -> R.string.fdb_err_offline
        else -> R.string.fdb_err_server
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(message),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (check.canSaveAnyway) {
                OutlinedButton(onClick = onSaveAnyway, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.key_save_anyway)) }
            }
            HelpLink(HelpLinks.food(check.error))
        }
    }
}

/** Optional, and for one feature (a video's description, Phase 4), so it waits under Advanced. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun YoutubeKey(savedKey: SecretText?, onKey: (String?) -> Unit, modifier: Modifier = Modifier) {
    var replacing by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = modifier) {
        Heading(R.string.settings_youtube_key)
        Text(stringResource(R.string.settings_youtube_key_body), style = MaterialTheme.typography.bodyMedium)
        if (savedKey != null && !replacing) {
            SavedKeyField(stringResource(R.string.fdb_usda_key), savedKey)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { replacing = true }) { Text(stringResource(R.string.key_replace)) }
                TextButton(onClick = { onKey(null) }) { Text(stringResource(R.string.fdb_remove_key)) }
            }
        } else {
            KeyEntry(
                label = stringResource(if (savedKey != null) R.string.key_new else R.string.fdb_usda_key),
                onSave = {
                    onKey(it)
                    replacing = false
                },
                onCancel = if (savedKey != null) ({ replacing = false }) else null,
            )
        }
    }
}

/**
 * Masked key entry with show/hide and Paste. [onCancel] null hides the Cancel button. The text is in plain `remember`,
 * never saved state, so a key being typed stays out of the activity's saved bundle.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun KeyEntry(label: String, onSave: (String) -> Unit, onCancel: (() -> Unit)?, saveLabel: String? = null, enabled: Boolean = true) {
    var key by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    SecureWhile(visible && key.isNotEmpty())
    OutlinedTextField(
        value = key,
        onValueChange = { key = it.trim() },
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    painterResource(if (visible) R.drawable.ic_visibility_off else R.drawable.ic_visibility),
                    stringResource(if (visible) R.string.fdb_hide_key else R.string.fdb_show_key),
                )
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = {
            scope.launch {
                clipboard.getClipEntry()?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.let { key = it.toString().trim() }
            }
        }) { Text(stringResource(R.string.fdb_paste)) }
        Button(
            onClick = {
                onSave(key)
                key = ""
            },
            enabled = enabled && key.length >= MIN_KEY_LENGTH,
        ) { Text(saveLabel ?: stringResource(R.string.editor_save)) }
        if (onCancel != null) TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
    }
}

/** Shorter than any real key: a half-pasted one. */
private const val MIN_KEY_LENGTH = 20
