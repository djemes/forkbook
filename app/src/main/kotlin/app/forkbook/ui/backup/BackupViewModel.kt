package app.forkbook.ui.backup

import android.net.Uri
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.core.data.backup.BackupFile
import app.forkbook.core.data.backup.BackupPreview
import app.forkbook.core.data.backup.BackupRepository
import app.forkbook.core.data.backup.BackupSecrets
import app.forkbook.core.data.backup.CoverArchive
import app.forkbook.core.data.backup.ForkbookExport
import app.forkbook.core.data.backup.ImportMode
import app.forkbook.core.data.backup.ImportSummary
import app.forkbook.core.data.backup.OpenedBackupFile
import app.forkbook.core.data.backup.ParsedBackup
import app.forkbook.core.data.backup.RejectReason
import app.forkbook.core.data.backup.folder.FolderBackupRepository
import app.forkbook.core.data.backup.folder.FolderProblem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

sealed interface BackupDialog {
    /** "Back up without encryption": what's inside, before the unlock and the file picker. */
    data object UnencryptedWarning : BackupDialog

    /** An encrypted backup was restored on a phone with no backup password: keep the one typed? */
    data object KeepPassword : BackupDialog

    /** What's in the picked file, before anything changes. [covers]: pictures it carries; [keys]: saved keys. */
    data class Preview(val preview: BackupPreview, val isSafetyBackup: Boolean, val covers: Int = 0, val keys: Int = 0) : BackupDialog

    /** The picked backup is password-protected; [wrong] after a wrong try. */
    data class Password(val wrong: Boolean) : BackupDialog

    data object ConfirmReplace : BackupDialog

    data class Done(val summary: ImportSummary) : BackupDialog

    data class Rejected(val reason: RejectReason) : BackupDialog

    data object ReadFailed : BackupDialog

    data object RestoreFailed : BackupDialog
}

sealed interface BackupNotice {
    data object Saved : BackupNotice

    data object SaveFailed : BackupNotice

    /** Back up now wrote to the folder, or why it couldn't. */
    data class Folder(val problem: FolderProblem?) : BackupNotice
}

/** How the next file from the picker is written. */
enum class SaveMode { ENCRYPTED, UNENCRYPTED }

data class BackupUiState(
    val busy: Boolean = false,
    val hasSafetyBackup: Boolean = false,
    val dialog: BackupDialog? = null,
    val notice: BackupNotice? = null,
    /** The screen opens the file picker for a backup, named for this mode. */
    val pickBackupFile: SaveMode? = null,
    /** A backup written for sharing: the screen opens Android's share sheet with it. */
    val share: Uri? = null,
    /** After the summary closes, ask [BackupDialog.KeepPassword]. */
    val offerKeepPassword: Boolean = false,
    /** A Replace set the backup's language: before Android 13 the screen recreates its activity to show it. */
    val recreateForLanguage: Boolean = false,
)

sealed interface BackupEvent {
    /** Encrypted, to the folder if one is chosen, else where the picker says. */
    data object BackUpNow : BackupEvent

    /** Encrypted, then Android's share sheet. */
    data object BackUpAndShare : BackupEvent

    data object Shared : BackupEvent

    data object AskUnencrypted : BackupEvent

    /** After the warning and the phone's unlock: the picker opens for the unencrypted copy. */
    data object UnencryptedConfirmed : BackupEvent

    /** Keeps the password a restored backup was opened with as this phone's backup password. */
    data object KeepPassword : BackupEvent

    /** The activity is being recreated for the restored language. */
    data object LanguageShown : BackupEvent

    /** The picker returned where to save (null = canceled). */
    data class SaveTo(val uri: Uri?) : BackupEvent

    data class Open(val uri: Uri) : BackupEvent

    data class Unlock(val password: String) : BackupEvent

    data object OpenSafetyBackup : BackupEvent

    data object Merge : BackupEvent

    data object AskReplace : BackupEvent

    data object Replace : BackupEvent

    data object DismissDialog : BackupEvent

    data object NoticeShown : BackupEvent
}

/** Settings › Backup & data's backups and restore, Forkcast's `BackupViewModel`. */
@HiltViewModel
class BackupViewModel @Inject constructor(
    private val backups: BackupRepository,
    private val documents: DocumentIo,
    private val archive: CoverArchive,
    private val file: BackupFile,
    private val folder: FolderBackupRepository,
    private val secrets: BackupSecrets,
    private val shares: BackupShares,
) : ViewModel() {

    private val _state = MutableStateFlow(BackupUiState())
    val state: StateFlow<BackupUiState> = _state.asStateFlow()

    /** The parsed file waiting on Merge or Replace; kept out of UiState because it can be large. */
    private var pending: ForkbookExport? = null

    /** The pending file was a zip whose covers are staged. */
    private var hasStagedCovers = false

    /** The protected file waiting for its password. */
    private var lockedUri: Uri? = null

    /** The keys inside the file waiting on Merge or Replace. */
    private var pendingSecrets: Map<String, String> = emptyMap()

    /** The password the pending file opened with; offered as this phone's if it has none. Never in UiState. */
    private var openedWith: String? = null

    init {
        refreshSafetyBackup()
    }

    /** `2026-10-29_0300_forkbook-backup[_unencrypted].forkbook`. */
    fun suggestedName(mode: SaveMode = SaveMode.ENCRYPTED): String = file.fileName(encrypted = mode == SaveMode.ENCRYPTED)

    @Suppress("CyclomaticComplexMethod") // One branch per event, as Forkcast's.
    fun onEvent(event: BackupEvent) {
        when (event) {
            BackupEvent.BackUpNow -> backUpNow()
            BackupEvent.BackUpAndShare -> share()
            BackupEvent.Shared -> _state.update { it.copy(share = null) }
            BackupEvent.AskUnencrypted -> _state.update { it.copy(dialog = BackupDialog.UnencryptedWarning) }
            BackupEvent.UnencryptedConfirmed -> _state.update { it.copy(dialog = null, pickBackupFile = SaveMode.UNENCRYPTED) }
            BackupEvent.KeepPassword -> {
                val pw = openedWith
                openedWith = null
                _state.update { it.copy(dialog = null) }
                if (pw != null) viewModelScope.launch { folder.setPassword(pw) }
            }
            is BackupEvent.SaveTo -> {
                val mode = _state.value.pickBackupFile
                _state.update { it.copy(pickBackupFile = null) }
                if (event.uri != null && mode != null) save(event.uri, mode)
            }
            is BackupEvent.Open -> work {
                lockedUri = null
                read(event.uri, password = null)
            }
            is BackupEvent.Unlock -> {
                val uri = lockedUri ?: return
                work { read(uri, event.password) }
            }
            BackupEvent.OpenSafetyBackup -> work {
                hasStagedCovers = false
                pendingSecrets = emptyMap()
                backups.readSafetyBackup()?.let { show(it, isSafetyBackup = true, covers = 0) }
            }
            BackupEvent.Merge -> runRestore(ImportMode.MERGE)
            BackupEvent.AskReplace -> _state.update { it.copy(dialog = BackupDialog.ConfirmReplace) }
            BackupEvent.Replace -> runRestore(ImportMode.REPLACE)
            BackupEvent.DismissDialog -> dismiss()
            BackupEvent.LanguageShown -> _state.update { it.copy(recreateForLanguage = false) }
            BackupEvent.NoticeShown -> _state.update { it.copy(notice = null) }
        }
    }

    private fun backUpNow() = viewModelScope.launch {
        if (folder.status.first().chosen) {
            _state.update { it.copy(busy = true) }
            val problem = folder.backupNow()
            _state.update { it.copy(busy = false, notice = BackupNotice.Folder(problem)) }
        } else {
            _state.update { it.copy(pickBackupFile = SaveMode.ENCRYPTED) }
        }
    }

    private fun dismiss() {
        if (_state.value.offerKeepPassword && _state.value.dialog is BackupDialog.Done) {
            _state.update { it.copy(dialog = BackupDialog.KeepPassword, offerKeepPassword = false) }
            return
        }
        if (hasStagedCovers) viewModelScope.launch { archive.discardStaged() }
        hasStagedCovers = false
        pending = null
        pendingSecrets = emptyMap()
        openedWith = null
        lockedUri = null
        _state.update { it.copy(dialog = null) }
    }

    private suspend fun read(uri: Uri, password: String?) {
        when (val opened = documents.readStream(uri) { file.open(it, password?.toCharArray()) }) {
            OpenedBackupFile.NeedsPassword, OpenedBackupFile.WrongPassword -> {
                lockedUri = uri
                _state.update { it.copy(dialog = BackupDialog.Password(wrong = opened == OpenedBackupFile.WrongPassword)) }
            }
            is OpenedBackupFile.Ok -> {
                lockedUri = null
                hasStagedCovers = opened.covers > 0
                pendingSecrets = opened.secrets
                openedWith = password?.takeIf { opened.encrypted }
                show(opened.json, isSafetyBackup = false, covers = opened.covers)
            }
        }
    }

    /** Encrypted with the backup password, or (after the warning and the unlock) readable. */
    private fun save(uri: Uri, mode: SaveMode) = viewModelScope.launch {
        _state.update { it.copy(busy = true) }
        var size: Long? = null
        val notice = try {
            val password = if (mode == SaveMode.ENCRYPTED) folder.password() ?: throw IOException("no backup password") else null
            documents.writeStream(uri) { out -> size = file.write(out, password?.toCharArray()) }
            folder.recordSaved(documents.displayName(uri) ?: file.fileName(mode == SaveMode.ENCRYPTED), size)
            BackupNotice.Saved
        } catch (_: IOException) {
            BackupNotice.SaveFailed
        } catch (_: SecurityException) {
            BackupNotice.SaveFailed
        }
        _state.update { it.copy(busy = false, notice = notice) }
    }

    /** An encrypted backup in the app's share folder, handed to the share sheet. */
    private fun share() = viewModelScope.launch {
        _state.update { it.copy(busy = true) }
        val name = file.fileName()
        val uri = try {
            val password = folder.password() ?: throw IOException("no backup password")
            shares.write(name) { out -> file.write(out, password.toCharArray()) }
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) { // FileProvider couldn't map the file.
            null
        }
        if (uri != null) folder.recordSaved(name, null)
        _state.update { it.copy(busy = false, share = uri, notice = if (uri == null) BackupNotice.SaveFailed else it.notice) }
    }

    private suspend fun show(text: String, isSafetyBackup: Boolean, covers: Int) {
        val dialog = when (val parsed = backups.parse(text)) {
            is ParsedBackup.Ok -> {
                pending = parsed.export
                BackupDialog.Preview(parsed.preview, isSafetyBackup, covers, pendingSecrets.size)
            }
            is ParsedBackup.Rejected -> {
                if (hasStagedCovers) archive.discardStaged()
                hasStagedCovers = false
                BackupDialog.Rejected(parsed.reason)
            }
        }
        _state.update { it.copy(dialog = dialog) }
    }

    private fun runRestore(mode: ImportMode) {
        val export = pending ?: return
        viewModelScope.launch {
            _state.update { it.copy(busy = true, dialog = null) }
            val dialog = try {
                BackupDialog.Done(backups.import(export, mode)).also {
                    if (hasStagedCovers) archive.commitStaged(backups.coversInUse())
                    // The keys too (owner, 2026-10-31: a backup restores everything).
                    secrets.restore(pendingSecrets, mode)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (@Suppress("TooGenericExceptionCaught") _: Exception) { // Room and file failures roll back: nothing changed.
                if (hasStagedCovers) archive.discardStaged()
                BackupDialog.RestoreFailed
            }
            pending = null
            pendingSecrets = emptyMap()
            hasStagedCovers = false
            // A phone without a backup password can keep the one this backup opened with.
            val offerPassword = dialog is BackupDialog.Done && openedWith != null && folder.password() == null
            if (!offerPassword) openedWith = null
            // Android 13 and later recreate the activity themselves when the app's language changes.
            val recreate = dialog is BackupDialog.Done && dialog.summary.languageChanged && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
            _state.update { it.copy(busy = false, dialog = dialog, offerKeepPassword = offerPassword, recreateForLanguage = recreate) }
            refreshSafetyBackup()
        }
    }

    /** Reads a file off the main thread and maps read errors to a dialog. */
    private fun work(block: suspend () -> Unit) = viewModelScope.launch {
        _state.update { it.copy(busy = true) }
        try {
            block()
        } catch (_: IOException) {
            _state.update { it.copy(dialog = BackupDialog.ReadFailed) }
        } catch (_: SecurityException) {
            _state.update { it.copy(dialog = BackupDialog.ReadFailed) }
        }
        _state.update { it.copy(busy = false) }
    }

    private fun refreshSafetyBackup() = viewModelScope.launch {
        val has = runCatching { backups.readSafetyBackup() != null }.getOrDefault(false)
        _state.update { it.copy(hasSafetyBackup = has) }
    }
}
