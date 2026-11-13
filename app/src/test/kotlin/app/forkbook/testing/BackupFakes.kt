package app.forkbook.testing

import app.forkbook.core.data.backup.folder.BackupNotice
import app.forkbook.core.data.backup.folder.CleanupPlan
import app.forkbook.core.data.backup.folder.CleanupResult
import app.forkbook.core.data.backup.folder.FolderBackupRepository
import app.forkbook.core.data.backup.folder.FolderProblem
import app.forkbook.core.data.backup.folder.FolderStatus
import app.forkbook.core.data.backup.folder.ReencryptResult
import app.forkbook.core.data.db.ClearedRecipesNotice
import app.forkbook.core.data.secrets.MissingKey
import app.forkbook.core.data.secrets.MissingKeysRepository
import app.forkbook.core.data.secrets.SecretName
import app.forkbook.core.data.settings.LastBackup
import app.forkbook.core.model.BackupSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** Forkcast's `FakeFolderBackupRepository`: the folder, password and cleanup in memory. */
class FakeFolderBackupRepository : FolderBackupRepository {
    val state = MutableStateFlow(FolderStatus(null, null, BackupSettings(), null, null, hasPassword = false))
    var problem: FolderProblem? = null
    var backups = 0
    val saved = mutableListOf<Pair<String, Long?>>()
    var password: String? = null
    var changedTo: String? = null
    var reencrypt = ReencryptResult(2, emptyList())
    var plan: CleanupPlan = CleanupPlan.NothingToDelete(null)
    val deleted = mutableListOf<String>()
    val noticeState = MutableStateFlow<BackupNotice?>(null)

    override val status: Flow<FolderStatus> = state
    override val notice: Flow<BackupNotice?> = noticeState

    override suspend fun dismissNotice(notice: BackupNotice) {
        noticeState.value = null
    }

    override suspend fun chooseFolder(tree: String) = problem.also { if (it == null) state.update { s -> s.copy(folder = tree, folderName = "Backups") } }

    override suspend fun forgetFolder() = state.update { it.copy(folder = null, folderName = null) }

    override suspend fun backupNow() = problem.also { if (it == null) backups++ }

    override suspend fun recordSaved(name: String, sizeBytes: Long?) {
        saved += name to sizeBytes
        state.update { it.copy(last = LastBackup(1L, name, null, sizeBytes)) }
    }

    override suspend fun updateSettings(transform: (BackupSettings) -> BackupSettings) = state.update { it.copy(settings = transform(it.settings)) }

    override suspend fun setPassword(password: String) {
        this.password = password
        state.update { it.copy(hasPassword = true) }
    }

    override suspend fun password(): String? = password

    override suspend fun changePassword(password: String): ReencryptResult {
        changedTo = password
        this.password = password
        return reencrypt
    }

    override suspend fun removePassword() {
        password = null
        state.update { it.copy(hasPassword = false, settings = it.settings.copy(auto = false)) }
    }

    override suspend fun cleanupPlan() = problem?.let { CleanupPlan.Failed(it) } ?: plan

    override suspend fun deleteOld(plan: CleanupPlan.Ready): CleanupResult {
        deleted += plan.delete.map { it.name }
        return CleanupResult(plan.delete.size, 0, plan.keep)
    }
}

class FakeMissingKeysRepository(initial: List<MissingKey> = emptyList()) : MissingKeysRepository {
    val state = MutableStateFlow(initial)
    val removed = mutableListOf<SecretName>()
    override val missing: Flow<List<MissingKey>> = state

    override suspend fun dismiss(ids: Collection<String>) = state.update { list -> list.filter { it.id !in ids } }

    override suspend fun keyRemoved(name: SecretName) {
        removed += name
    }

    override fun start(scope: CoroutineScope) = Unit
}

class FakeClearedRecipesNotice(due: Boolean = false) : ClearedRecipesNotice {
    val state = MutableStateFlow(due)
    override val pending: Flow<Boolean> = state

    override suspend fun dismiss() {
        state.value = false
    }
}
