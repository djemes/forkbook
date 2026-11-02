package app.forkbook.core.data.backup

import app.forkbook.core.data.Clock
import app.forkbook.core.data.secrets.SecretName
import app.forkbook.core.data.secrets.SecretStore
import app.forkbook.core.data.settings.DevicePrefs
import app.forkbook.core.data.settings.LastBackup
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject
import javax.inject.Singleton

/** Whether a backup password is set (never the password), and the last backup this phone made. */
data class BackupStatus(val hasPassword: Boolean, val last: LastBackup?)

/**
 * The backup password and the last backup, the part of Forkcast's `FolderBackupRepository` that Back up now, Back up and
 * share and the password section need (Phase 7.2). Phase 7.3 adds the folder: automatic backups, re-encrypting the
 * folder's backups on a change, and turning automatic backup off with the password.
 */
interface BackupStatusRepository {
    val status: Flow<BackupStatus>

    /** A backup the user saved or shared counts as the last backup. */
    suspend fun recordSaved(name: String, sizeBytes: Long?)

    /** Sets the backup password the first time (a change goes through [changePassword]). */
    suspend fun setPassword(password: String)

    /** The backup password, for a backup, or for showing or copying it after the phone's unlock; null when none is set. */
    suspend fun password(): String?

    /** Keeps [password] for backups from now on; files already saved keep the password they were made with. */
    suspend fun changePassword(password: String)

    /** Removes the backup password: Back up now and Back up and share wait for a new one. */
    suspend fun removePassword()
}

@Singleton
class DefaultBackupStatusRepository @Inject constructor(
    private val device: DevicePrefs,
    private val secrets: SecretStore,
    private val clock: Clock,
) : BackupStatusRepository {

    override val status: Flow<BackupStatus> = combine(device.state, secrets.present) { d, present ->
        BackupStatus(hasPassword = SecretName.BACKUP_PASSWORD in present, last = d.lastBackup)
    }

    override suspend fun recordSaved(name: String, sizeBytes: Long?) =
        device.update { it.copy(lastBackup = LastBackup(clock.now(), name, null, sizeBytes)) }

    override suspend fun setPassword(password: String) = secrets.set(SecretName.BACKUP_PASSWORD, password)

    override suspend fun password(): String? = secrets.get(SecretName.BACKUP_PASSWORD)

    override suspend fun changePassword(password: String) = secrets.set(SecretName.BACKUP_PASSWORD, password)

    override suspend fun removePassword() = secrets.set(SecretName.BACKUP_PASSWORD, null)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class BackupModule {
    @Binds
    abstract fun backups(impl: RoomBackupRepository): BackupRepository

    @Binds
    abstract fun status(impl: DefaultBackupStatusRepository): BackupStatusRepository
}
