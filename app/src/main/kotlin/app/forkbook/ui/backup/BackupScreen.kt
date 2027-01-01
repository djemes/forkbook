package app.forkbook.ui.backup

import android.content.Intent
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.R
import app.forkbook.core.data.backup.BackupFile
import app.forkbook.core.data.backup.BackupPreview
import app.forkbook.core.data.backup.ImportMode
import app.forkbook.core.data.backup.RejectReason
import app.forkbook.core.data.settings.LastBackup
import app.forkbook.ui.common.DeviceAuth
import app.forkbook.ui.common.NoScreenLockDialog
import app.forkbook.ui.help.HelpEntry
import app.forkbook.ui.help.HelpLink
import app.forkbook.ui.help.HelpLinks
import app.forkbook.ui.help.LocalHelp
import app.forkbook.ui.help.showError
import app.forkbook.ui.settings.SettingsScaffold
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Settings › Backup & data (SET-6), Forkcast's screen control for control (planning/ARCHITECTURE.md §10). */
@Composable
fun BackupRoute(
    onBack: () -> Unit,
    viewModel: BackupViewModel = hiltViewModel(),
    auto: AutoBackupViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val autoState by auto.state.collectAsStateWithLifecycle()
    val onEvent = viewModel::onEvent
    val context = LocalContext.current

    val saveBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BACKUP_MIME_TYPE)) { uri ->
        onEvent(BackupEvent.SaveTo(uri))
    }
    LaunchedEffect(state.pickBackupFile) {
        state.pickBackupFile?.let { saveBackup.launch(viewModel.suggestedName(it)) }
    }
    val shareTitle = stringResource(R.string.backup_share_title)
    LaunchedEffect(state.share) {
        val uri = state.share ?: return@LaunchedEffect
        onEvent(BackupEvent.Shared)
        val send = Intent(Intent.ACTION_SEND)
            .setType(BACKUP_MIME_TYPE)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, shareTitle))
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { onEvent(BackupEvent.Open(it)) }
    }

    // The unencrypted copy asks for the phone's unlock after its warning, as in Forkcast.
    var noLock by rememberSaveable { mutableStateOf(false) }
    val unlockTitle = stringResource(R.string.bpw_unlock_title)
    val unencryptedSubtitle = stringResource(R.string.backup_unencrypted_unlock)
    if (noLock) NoScreenLockDialog(onDismiss = { noLock = false }, body = stringResource(R.string.backup_unencrypted_no_lock))
    val confirmUnencrypted = {
        if (!DeviceAuth.hasScreenLock(context)) {
            onEvent(BackupEvent.DismissDialog)
            noLock = true
        } else {
            DeviceAuth.authenticate(
                context,
                unlockTitle,
                unencryptedSubtitle,
                onSuccess = { onEvent(BackupEvent.UnencryptedConfirmed) },
                onFailure = { onEvent(BackupEvent.DismissDialog) },
            )
        }
    }

    var askPassword by rememberSaveable { mutableStateOf<PasswordAsk?>(null) }
    BackupScreen(
        state = state,
        onEvent = onEvent,
        // ".forkbook" has no registered type, so the picker shows every file.
        onRestore = { open.launch(arrayOf("*/*")) },
        onBack = onBack,
        hasPassword = autoState.status.hasPassword,
        last = autoState.status.last,
        exampleName = viewModel.suggestedName(),
        passwordSection = { snackbar ->
            BackupPasswordSectionRoute(auto, autoState, ask = askPassword, onAsk = { askPassword = it }, snackbar = snackbar)
        },
        autoSection = { AutoBackupSectionRoute(auto, autoState, needPassword = { askPassword = PasswordAsk.NEW_THEN_AUTO }) },
        onUnencryptedContinue = confirmUnencrypted,
    )
}

/** ".forkbook" has no registered type; the picker and the share sheet get this. */
private const val BACKUP_MIME_TYPE = BackupFile.MIME_TYPE

/**
 * Backup password first (every backup needs it), then Back up now and Back up and share (greyed out without a
 * password: a tap says why), automatic backup, restore, and the red unencrypted copy.
 */
@Composable
fun BackupScreen(
    state: BackupUiState,
    onEvent: (BackupEvent) -> Unit,
    onRestore: () -> Unit,
    onBack: () -> Unit,
    hasPassword: Boolean = false,
    last: LastBackup? = null,
    /** A file name as backups get it, for the naming note. */
    exampleName: String = "",
    passwordSection: @Composable (SnackbarHostState) -> Unit = {},
    /** Automatic backup to a chosen folder. */
    autoSection: @Composable () -> Unit = {},
    onUnencryptedContinue: () -> Unit = {},
) {
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val openHelp = LocalHelp.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(state.notice) {
        val notice = state.notice ?: return@LaunchedEffect
        onEvent(BackupEvent.NoticeShown)
        // Not in this effect: clearing the notice ends it, and the snackbar with it.
        scope.launch {
            when (notice) {
                BackupNotice.Saved -> snackbar.showSnackbar(resources.getString(R.string.backup_saved))
                BackupNotice.SaveFailed -> snackbar.showError(resources.getString(R.string.backup_save_failed), resources.getString(R.string.help_link)) {
                    openHelp(HelpEntry.BACKUP_SAVE_FAILED)
                }
                is BackupNotice.Folder -> when (val problem = notice.problem) {
                    null -> snackbar.showSnackbar(resources.getString(R.string.backup_backed_up))
                    else -> snackbar.showError(resources.getString(folderProblemText(problem)), resources.getString(R.string.help_link)) {
                        openHelp(HelpLinks.folder(problem))
                    }
                }
            }
        }
    }
    val needsPassword = stringResource(R.string.backup_needs_password)
    // Greyed out but still tappable without a password, so the tap can say why (as Forkcast).
    val encrypted: (BackupEvent) -> Unit = { event ->
        if (hasPassword) onEvent(event) else scope.launch { snackbar.showSnackbar(needsPassword) }
    }

    Box(Modifier.fillMaxSize()) {
        SettingsScaffold(title = stringResource(R.string.settings_backup_data), onBack = onBack) {
            val working = stringResource(R.string.backup_working)
            if (state.busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth().semantics { contentDescription = working })
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp)) {
                passwordSection(snackbar)

                SectionTitle(R.string.backup_title, Modifier.padding(top = 16.dp))
                Text(stringResource(R.string.backup_contents), style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NeedsPasswordButton(R.string.backup_now, hasPassword, enabled = !state.busy, filled = true) { encrypted(BackupEvent.BackUpNow) }
                    NeedsPasswordButton(R.string.backup_share, hasPassword, enabled = !state.busy, filled = false) { encrypted(BackupEvent.BackUpAndShare) }
                }
                LastBackupLine(last)
                Text(
                    stringResource(R.string.backup_naming, exampleName),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Column(Modifier.padding(top = 16.dp)) { autoSection() }

                SectionTitle(R.string.backup_restore_title, Modifier.padding(top = 16.dp))
                OutlinedButton(onClick = onRestore, enabled = !state.busy, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.backup_restore))
                }
                if (state.hasSafetyBackup) {
                    Text(stringResource(R.string.backup_restore_safety_body), style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = { onEvent(BackupEvent.OpenSafetyBackup) }, enabled = !state.busy, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.backup_restore_safety))
                    }
                }

                // A copy anyone could read: set apart, in red, behind a warning and the phone's unlock.
                OutlinedButton(
                    onClick = { onEvent(BackupEvent.AskUnencrypted) },
                    enabled = !state.busy,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                    modifier = Modifier.padding(top = 16.dp).heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.backup_unencrypted)) }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(16.dp))
    }

    state.dialog?.let { BackupDialogs(it, onEvent, onUnencryptedContinue = onUnencryptedContinue) }
    RecreateForLanguage(state.recreateForLanguage, onEvent)
}

/**
 * Before Android 13, a language a Replace restored shows once the activity is recreated, as Settings › Language does;
 * the restore's summary stays open across it.
 */
@Composable
internal fun RecreateForLanguage(pending: Boolean, onEvent: (BackupEvent) -> Unit) {
    val activity = LocalActivity.current
    LaunchedEffect(pending) {
        if (pending) {
            onEvent(BackupEvent.LanguageShown)
            activity?.recreate()
        }
    }
}

/** Looks disabled without a password but stays tappable; TalkBack hears why. */
@Composable
private fun NeedsPasswordButton(label: Int, hasPassword: Boolean, enabled: Boolean, filled: Boolean, onClick: () -> Unit) {
    val why = stringResource(R.string.backup_needs_password_short)
    val modifier = Modifier
        .heightIn(min = 48.dp)
        .then(if (hasPassword) Modifier else Modifier.semantics { stateDescription = why })
    val content: @Composable RowScope.() -> Unit = { Text(stringResource(label)) }
    if (filled) {
        val colors = if (hasPassword) {
            ButtonDefaults.buttonColors()
        } else {
            ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = DISABLED_CONTAINER),
                contentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = DISABLED_CONTENT),
            )
        }
        Button(onClick = onClick, enabled = enabled, colors = colors, modifier = modifier, content = content)
    } else {
        val colors = if (hasPassword) {
            ButtonDefaults.outlinedButtonColors()
        } else {
            ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = DISABLED_CONTENT))
        }
        OutlinedButton(onClick = onClick, enabled = enabled, colors = colors, modifier = modifier, content = content)
    }
}

/** Material's disabled look. */
private const val DISABLED_CONTAINER = 0.12f
private const val DISABLED_CONTENT = 0.38f

@Composable
private fun SectionTitle(title: Int, modifier: Modifier = Modifier) {
    Text(stringResource(title), style = MaterialTheme.typography.titleMedium, modifier = modifier.semantics { heading() })
}

/** "Last backup: Oct 24, 3:00 AM · 2026-10-24_0300_forkbook-backup.forkbook · 1.2 MB", or "No backup yet." */
@Composable
fun LastBackupLine(last: LastBackup?) {
    val context = LocalContext.current
    val text = if (last == null) {
        stringResource(R.string.backup_none_yet)
    } else {
        val time = DateUtils.formatDateTime(context, last.at, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH)
        val details = listOfNotNull(last.place ?: last.name.takeIf { it.isNotBlank() }, last.sizeBytes?.let { Formatter.formatShortFileSize(context, it) })
        if (details.isEmpty()) {
            stringResource(R.string.backup_last, time)
        } else {
            stringResource(R.string.backup_last_details, time, details.joinToString(stringResource(R.string.backup_detail_separator)))
        }
    }
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/**
 * [newPhone]: opened from first run's "Restore a backup", as Forkcast's. Nothing is on the phone yet, so the preview
 * offers one Restore (a replace, which also brings the backup's settings and units) instead of Merge or Replace.
 */
@Composable
internal fun BackupDialogs(dialog: BackupDialog, onEvent: (BackupEvent) -> Unit, newPhone: Boolean = false, onUnencryptedContinue: () -> Unit = {}) {
    val dismiss = { onEvent(BackupEvent.DismissDialog) }
    when (dialog) {
        BackupDialog.UnencryptedWarning -> AlertDialog(
            onDismissRequest = dismiss,
            title = { Text(stringResource(R.string.backup_unencrypted_title)) },
            text = { Text(stringResource(R.string.backup_unencrypted_body)) },
            confirmButton = {
                TextButton(onClick = onUnencryptedContinue) { Text(stringResource(R.string.backup_unencrypted_continue), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) } },
        )
        BackupDialog.KeepPassword -> AlertDialog(
            onDismissRequest = dismiss,
            title = { Text(stringResource(R.string.bpw_keep_title)) },
            text = { Text(stringResource(R.string.bpw_keep_body)) },
            confirmButton = { TextButton(onClick = { onEvent(BackupEvent.KeepPassword) }) { Text(stringResource(R.string.bpw_keep_yes)) } },
            dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.bpw_keep_no)) } },
        )
        is BackupDialog.Password -> UnlockBackupDialog(dialog.wrong, onUnlock = { onEvent(BackupEvent.Unlock(it)) }, onDismiss = dismiss)
        is BackupDialog.Preview -> AlertDialog(
            onDismissRequest = dismiss,
            title = { Text(stringResource(if (dialog.isSafetyBackup) R.string.backup_preview_safety_title else R.string.backup_preview_title)) },
            text = { PreviewText(dialog.preview, dialog.covers, dialog.keys, newPhone) },
            confirmButton = {
                if (newPhone) {
                    TextButton(onClick = { onEvent(BackupEvent.Replace) }) { Text(stringResource(R.string.onb_restore_confirm)) }
                } else {
                    TextButton(onClick = { onEvent(BackupEvent.Merge) }) { Text(stringResource(R.string.backup_merge)) }
                }
            },
            dismissButton = {
                TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) }
                if (!newPhone) TextButton(onClick = { onEvent(BackupEvent.AskReplace) }) { Text(stringResource(R.string.backup_replace_ellipsis)) }
            },
        )
        BackupDialog.ConfirmReplace -> AlertDialog(
            onDismissRequest = dismiss,
            title = { Text(stringResource(R.string.backup_replace_title)) },
            text = { Text(stringResource(R.string.backup_replace_body)) },
            confirmButton = {
                TextButton(onClick = { onEvent(BackupEvent.Replace) }) {
                    Text(stringResource(R.string.backup_replace), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) } },
        )
        is BackupDialog.Done -> MessageDialog(
            title = stringResource(R.string.backup_done_title),
            body = with(dialog.summary) {
                if (mode == ImportMode.MERGE) {
                    stringResource(R.string.backup_done_merge, added, updated, unchanged)
                } else {
                    pluralStringResource(R.plurals.backup_done_replace, added, added)
                }
            },
            onDismiss = dismiss,
        )
        is BackupDialog.Rejected -> MessageDialog(
            title = stringResource(R.string.backup_rejected_title),
            body = stringResource(
                when (dialog.reason) {
                    RejectReason.NEWER_VERSION -> R.string.backup_rejected_newer
                    RejectReason.OLD_VERSION -> R.string.backup_rejected_older
                    RejectReason.NOT_FORKBOOK -> R.string.backup_rejected_other
                    RejectReason.UNREADABLE -> R.string.backup_rejected_unreadable
                },
            ),
            onDismiss = dismiss,
            help = HelpLinks.restore(dialog.reason),
        )
        BackupDialog.ReadFailed ->
            MessageDialog(stringResource(R.string.backup_rejected_title), stringResource(R.string.backup_read_failed), dismiss, HelpEntry.BACKUP_RESTORE_FAILED)
        BackupDialog.RestoreFailed ->
            MessageDialog(stringResource(R.string.backup_rejected_title), stringResource(R.string.backup_restore_failed), dismiss, HelpEntry.BACKUP_RESTORE_FAILED)
    }
}

@Composable
private fun PreviewText(preview: BackupPreview, covers: Int, keys: Int, newPhone: Boolean = false) {
    val locale = LocalLocale.current.platformLocale
    val dateTimeFormat = remember(locale) { DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale) }
    // Scrolls at large text sizes, so Merge and Replace stay reachable.
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        preview.exportedAt?.let {
            Text(stringResource(R.string.backup_preview_made, dateTimeFormat.format(it.atZone(ZoneId.systemDefault())), preview.appVersion))
        }
        with(preview.counts) {
            Text(stringResource(R.string.backup_preview_recipes, recipes))
            if (shoppingItems > 0) Text(stringResource(R.string.backup_preview_shopping, shoppingItems))
            if (plannedMeals > 0) Text(stringResource(R.string.backup_preview_planned, plannedMeals))
            if (aiServices > 0) Text(stringResource(R.string.backup_preview_ai_services, aiServices))
            if (reviews > 0) Text(stringResource(R.string.backup_preview_reviews, reviews))
        }
        if (preview.olderRecipes > 0) Text(pluralStringResource(R.plurals.backup_preview_older_recipes, preview.olderRecipes, preview.olderRecipes))
        if (keys > 0) Text(stringResource(R.string.backup_preview_keys, keys))
        if (preview.aiServers.isNotEmpty()) AiServersNote(preview.aiServers)
        Text(if (covers > 0) stringResource(R.string.backup_preview_covers, covers) else stringResource(R.string.backup_preview_no_covers))
        Text(
            stringResource(if (newPhone) R.string.onb_restore_choices else R.string.backup_preview_choices),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/** Servers named by the file's AI services, as in Forkcast: they arrive turned off. */
@Composable
internal fun AiServersNote(servers: List<String>) {
    Text(
        stringResource(R.string.backup_ai_servers, servers.joinToString(", ")),
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(top = 4.dp),
    )
}

/** [help]: the entry a refusal links to; its "Help" closes the dialog on the way. */
@Composable
private fun MessageDialog(title: String, body: String, onDismiss: () -> Unit, help: HelpEntry? = null) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_ok)) } },
        dismissButton = if (help != null) ({ HelpLink(help, onOpen = onDismiss) }) else null,
    )
}
