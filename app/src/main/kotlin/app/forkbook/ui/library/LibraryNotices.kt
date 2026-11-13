package app.forkbook.ui.library

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.R
import app.forkbook.core.data.backup.folder.BackupNotice
import app.forkbook.core.data.backup.folder.FolderBackupRepository
import app.forkbook.core.data.db.ClearedRecipesNotice
import app.forkbook.core.data.secrets.MissingKey
import app.forkbook.core.data.secrets.MissingKeysRepository
import app.forkbook.ui.help.HelpEntry
import app.forkbook.ui.help.HelpLink
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * What the Library says above the recipes, as Forkcast's Today does above the meals: keys to add again, a backup due, and
 * a crash report from the last time the app closed on an error. Once, after the update to recipe format 2, that the
 * betas' recipes were removed ([recipesCleared], Phase 8.17).
 */
data class LibraryNotices(
    val missingKeys: List<MissingKey> = emptyList(),
    val backup: BackupNotice? = null,
    val crash: Boolean = false,
    val recipesCleared: Boolean = false,
) {
    val isEmpty: Boolean get() = missingKeys.isEmpty() && backup == null && !crash && !recipesCleared
}

@HiltViewModel
class LibraryNoticesViewModel @Inject constructor(
    private val backups: FolderBackupRepository,
    private val keys: MissingKeysRepository,
    private val cleared: ClearedRecipesNotice,
) : ViewModel() {
    val state: StateFlow<LibraryNotices> = combine(keys.missing, backups.notice, cleared.pending) { missing, backup, recipesCleared ->
        LibraryNotices(missing, backup, recipesCleared = recipesCleared)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), LibraryNotices())

    /** Copy the template or Not now: the card about the removed recipes doesn't come back. */
    fun dismissCleared() = viewModelScope.launch { cleared.dismiss() }

    fun dismissKeys() = viewModelScope.launch { keys.dismiss(state.value.missingKeys.map { it.id }) }

    fun dismissBackup() = viewModelScope.launch { state.value.backup?.let { backups.dismissNotice(it) } }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

/** Where the cards' buttons lead. */
data class NoticeActions(
    /** Settings › AI services when an AI key is missing, else Food databases (as Forkcast's openKeys). */
    val addKeys: (anyAi: Boolean) -> Unit = {},
    val dismissKeys: () -> Unit = {},
    val backUp: () -> Unit = {},
    val dismissBackup: () -> Unit = {},
    val saveCrash: (Uri) -> Unit = {},
    val dismissCrash: () -> Unit = {},
    /** The removed recipes' card: copies the AI template, then the card goes. */
    val copyTemplate: () -> Unit = {},
    val dismissCleared: () -> Unit = {},
)

/**
 * The cards in Forkcast's order: missing keys first, then the backup reminder, then the crash report. The removed
 * recipes' card, which Forkcast has no counterpart for, comes before them: it explains an empty Library.
 */
@Composable
fun LibraryNoticeCards(notices: LibraryNotices, actions: NoticeActions, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (notices.recipesCleared) ClearedRecipesCard(onCopy = actions.copyTemplate, onDismiss = actions.dismissCleared)
        if (notices.missingKeys.isNotEmpty()) {
            MissingKeysCard(notices.missingKeys, onAdd = { actions.addKeys(notices.missingKeys.any { it.isAi }) }, onDismiss = actions.dismissKeys)
        }
        if (notices.backup != null) BackupNoticeCard(onOpen = actions.backUp, onDismiss = actions.dismissBackup)
        if (notices.crash) CrashReportCard(onSave = actions.saveCrash, onDiscard = actions.dismissCrash)
    }
}

/**
 * Forkcast's `MissingKeysCard`: Android's own backup never carries keys, so after it restores Forkbook onto a phone this
 * asks for them once, naming what's missing. "Not now" stops asking about these keys.
 */
@Composable
private fun MissingKeysCard(missing: List<MissingKey>, onAdd: () -> Unit, onDismiss: () -> Unit) {
    val usda = stringResource(R.string.missing_keys_usda)
    val youtube = stringResource(R.string.missing_keys_youtube)
    val names = missing.joinToString(", ") {
        it.profileName ?: if (it.id == MissingKeysRepository.YOUTUBE) youtube else usda
    }
    NoticeCard(
        title = stringResource(R.string.missing_keys_title),
        body = stringResource(R.string.missing_keys_body, names),
        container = MaterialTheme.colorScheme.tertiaryContainer,
        content = MaterialTheme.colorScheme.onTertiaryContainer,
    ) {
        HelpLink(HelpEntry.BACKUP_NEW_PHONE)
        TextButton(onClick = onDismiss) { Text(stringResource(R.string.missing_keys_not_now)) }
        TextButton(onClick = onAdd) { Text(stringResource(R.string.missing_keys_add)) }
    }
}

/** Forkcast's `BackupNoticeCard`: "Not now" puts it off (it comes back after another 14 days); Back up opens Backup & data. */
@Composable
private fun BackupNoticeCard(onOpen: () -> Unit, onDismiss: () -> Unit) {
    NoticeCard(
        title = stringResource(R.string.backup_notice_reminder_title),
        body = stringResource(R.string.backup_notice_reminder_body),
        container = MaterialTheme.colorScheme.secondaryContainer,
        content = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_notice_not_now)) }
        TextButton(onClick = onOpen) { Text(stringResource(R.string.backup_notice_back_up)) }
    }
}

/**
 * Once, after the update to recipe format 2 (Phase 8.17, §9; owner 2026-11-10): the betas' recipes were removed, and
 * the AI template brings them back in the new format.
 */
@Composable
private fun ClearedRecipesCard(onCopy: () -> Unit, onDismiss: () -> Unit) {
    NoticeCard(
        title = stringResource(R.string.cleared_recipes_title),
        body = stringResource(R.string.cleared_recipes_body),
        container = MaterialTheme.colorScheme.tertiaryContainer,
        content = MaterialTheme.colorScheme.onTertiaryContainer,
    ) {
        HelpLink(HelpEntry.AI_TEMPLATE)
        TextButton(onClick = onDismiss) { Text(stringResource(R.string.cleared_recipes_not_now)) }
        TextButton(onClick = onCopy) { Text(stringResource(R.string.cleared_recipes_copy)) }
    }
}

@Composable
internal fun NoticeCard(title: String, body: String, container: Color, content: Color, buttons: @Composable () -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(container)
            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = content, modifier = Modifier.semantics { heading() })
        Text(body, style = MaterialTheme.typography.bodyMedium, color = content, modifier = Modifier.padding(end = 8.dp))
        FlowRow(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) { buttons() }
    }
}
