package app.forkbook.ui.backup

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.data.backup.folder.CleanupPlan
import app.forkbook.core.data.backup.folder.CleanupResult
import app.forkbook.core.data.backup.folder.FolderFile
import app.forkbook.core.data.backup.folder.NotRestorable
import app.forkbook.ui.help.HelpEntry
import app.forkbook.ui.help.HelpLink
import app.forkbook.ui.theme.ForkbookTheme

// Delete old backups, the part of Forkcast's AutoBackupSection.kt after the check.

/** "Oct 24, 3:00 AM" from the file's time, else its name. */
@Composable
private fun fileTime(f: FolderFile): String {
    val context = LocalContext.current
    return f.modifiedAt?.let {
        DateUtils.formatDateTime(context, it, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH)
    } ?: f.name
}

@Composable
internal fun cleanupResultText(r: CleanupResult): String {
    val kept = fileTime(r.kept)
    return if (r.failed == 0) {
        pluralStringResource(R.plurals.backup_cleanup_done, r.deleted, r.deleted, kept)
    } else {
        pluralStringResource(R.plurals.backup_cleanup_partial, r.deleted, r.deleted, r.failed, kept)
    }
}

/**
 * "Delete old backups" after the check: how many go (with their dates) and which one stays; or why nothing can go yet,
 * with Back up now when the newest backup can't be restored.
 */
@Composable
internal fun CleanupDialog(plan: CleanupPlan, actions: AutoBackupActions) {
    when (plan) {
        is CleanupPlan.Ready -> {
            val oldest = plan.delete.minWithOrNull(compareBy<FolderFile> { it.modifiedAt ?: 0L }) ?: plan.delete.last()
            val newest = plan.delete.maxWithOrNull(compareBy<FolderFile> { it.modifiedAt ?: 0L }) ?: plan.delete.first()
            AlertDialog(
                onDismissRequest = actions.closeCleanup,
                title = { Text(pluralStringResource(R.plurals.backup_cleanup_title, plan.delete.size, plan.delete.size)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            if (plan.delete.size == 1) {
                                stringResource(R.string.backup_cleanup_single, fileTime(oldest))
                            } else {
                                stringResource(R.string.backup_cleanup_range, fileTime(oldest), fileTime(newest))
                            },
                        )
                        Text(stringResource(R.string.backup_cleanup_keep, fileTime(plan.keep)), color = ForkbookTheme.colors.pine)
                    }
                },
                confirmButton = {
                    TextButton(onClick = actions.confirmCleanup) {
                        Text(stringResource(R.string.backup_cleanup_delete), color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = { TextButton(onClick = actions.closeCleanup) { Text(stringResource(R.string.cancel)) } },
            )
        }
        is CleanupPlan.NothingToDelete -> AlertDialog(
            onDismissRequest = actions.closeCleanup,
            title = { Text(stringResource(R.string.backup_cleanup_nothing_title)) },
            text = {
                Text(plan.keep?.let { stringResource(R.string.backup_cleanup_nothing_one, fileTime(it)) } ?: stringResource(R.string.backup_cleanup_nothing_none))
            },
            confirmButton = { TextButton(onClick = actions.closeCleanup) { Text(stringResource(R.string.backup_ok)) } },
        )
        is CleanupPlan.LatestNotRestorable -> AlertDialog(
            onDismissRequest = actions.closeCleanup,
            title = { Text(stringResource(R.string.backup_cleanup_first_title)) },
            text = {
                val time = fileTime(plan.latest)
                Column {
                    Text(
                        when (plan.reason) {
                            NotRestorable.OLD_FORMAT -> stringResource(R.string.backup_cleanup_old_format, time)
                            NotRestorable.UNREADABLE -> stringResource(R.string.backup_cleanup_unreadable, time)
                            NotRestorable.PASSWORD -> stringResource(R.string.backup_cleanup_password, time)
                        },
                    )
                    HelpLink(
                        if (plan.reason == NotRestorable.PASSWORD) HelpEntry.BACKUP_PASSWORD else HelpEntry.BACKUP_RESTORE_FAILED,
                        onOpen = actions.closeCleanup,
                    )
                }
            },
            confirmButton = { TextButton(onClick = actions.backupThenCleanup) { Text(stringResource(R.string.backup_now)) } },
            dismissButton = { TextButton(onClick = actions.closeCleanup) { Text(stringResource(R.string.cancel)) } },
        )
        is CleanupPlan.Failed -> Unit
    }
}
