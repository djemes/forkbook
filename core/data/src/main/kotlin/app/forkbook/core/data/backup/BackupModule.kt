package app.forkbook.core.data.backup

import app.forkbook.core.data.backup.folder.BackupFolder
import app.forkbook.core.data.backup.folder.DefaultFolderBackupRepository
import app.forkbook.core.data.backup.folder.FolderBackupRepository
import app.forkbook.core.data.backup.folder.SafBackupFolder
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class BackupModule {
    @Binds
    abstract fun backups(impl: RoomBackupRepository): BackupRepository

    @Binds
    abstract fun folderBackups(impl: DefaultFolderBackupRepository): FolderBackupRepository

    @Binds
    abstract fun folder(impl: SafBackupFolder): BackupFolder
}
