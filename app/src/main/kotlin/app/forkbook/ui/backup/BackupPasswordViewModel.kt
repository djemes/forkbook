package app.forkbook.ui.backup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.core.data.backup.BackupStatus
import app.forkbook.core.data.backup.BackupStatusRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class BackupPasswordUiState(
    val status: BackupStatus = BackupStatus(hasPassword = false, last = null),
    /** The backup password, shown after the phone's unlock until the dialog closes. */
    val shownPassword: String? = null,
    /** A change just finished, until its message is shown. */
    val changed: Boolean = false,
)

/**
 * The backup password section, the password half of Forkcast's `AutoBackupViewModel`. Phase 7.3 joins the automatic
 * backup to it: the first password from the automatic-backup switch, and a change re-encrypting the folder's backups.
 */
@HiltViewModel
class BackupPasswordViewModel @Inject constructor(
    private val backups: BackupStatusRepository,
) : ViewModel() {

    private val local = MutableStateFlow(BackupPasswordUiState())

    val state: StateFlow<BackupPasswordUiState> = combine(local, backups.status) { l, s -> l.copy(status = s) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), local.value)

    fun setPassword(password: String) = viewModelScope.launch { backups.setPassword(password) }

    /** After the unlock. */
    fun showPassword() = viewModelScope.launch { local.update { it.copy(shownPassword = backups.password()) } }

    fun hidePassword() = local.update { it.copy(shownPassword = null) }

    fun changePassword(password: String) = viewModelScope.launch {
        backups.changePassword(password)
        local.update { it.copy(changed = true) }
    }

    fun removePassword() = viewModelScope.launch { backups.removePassword() }

    fun messageShown() = local.update { it.copy(changed = false) }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
