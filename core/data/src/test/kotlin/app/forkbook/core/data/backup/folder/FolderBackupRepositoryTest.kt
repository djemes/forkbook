package app.forkbook.core.data.backup.folder

import android.content.Context
import androidx.datastore.core.DataStoreFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.backup.BackupFile
import app.forkbook.core.data.backup.BackupRepository
import app.forkbook.core.data.backup.BackupSecrets
import app.forkbook.core.data.backup.CoverArchive
import app.forkbook.core.data.backup.ForkbookExport
import app.forkbook.core.data.backup.ImportMode
import app.forkbook.core.data.backup.ImportSummary
import app.forkbook.core.data.backup.Kdf
import app.forkbook.core.data.backup.OpenedBackupFile
import app.forkbook.core.data.backup.ParsedBackup
import app.forkbook.core.data.backup.RejectReason
import app.forkbook.core.data.backup.preview
import app.forkbook.core.data.backup.testSecretStore
import app.forkbook.core.data.settings.AppSettingsSerializer
import app.forkbook.core.data.settings.DevicePrefs
import app.forkbook.core.data.settings.DeviceState
import app.forkbook.core.data.settings.LastBackup
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.model.RetentionPreset
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.ConscryptMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Forkcast's `FolderBackupRepositoryTest`: retention, re-encrypting, Delete old backups, and the reminder. */
// The JDK's own AES-GCM for password-protected backups (see BackupCryptoTest).
@ConscryptMode(ConscryptMode.Mode.OFF)
@RunWith(AndroidJUnit4::class)
class FolderBackupRepositoryTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val now = Instant.parse("2026-10-26T07:00:00Z").toEpochMilli()
    private val zone = ZoneId.of("America/New_York")
    private val settings = SettingsRepository(DataStoreFactory.create(AppSettingsSerializer) { File(context.filesDir, "settings-folder-${System.nanoTime()}.json") })
    private val device = DevicePrefs(context).also { d -> d.update { DeviceState() } }
    private val secrets = testSecretStore(context, "secrets-folder-${System.nanoTime()}")
    private val folder = DirFolder(File(context.cacheDir, "folder-${System.nanoTime()}").apply { mkdirs() })
    private val archive = CoverArchive(context)
    private val exports = FakeExports()
    private val backupFile = BackupFile(exports, archive, BackupSecrets(secrets), "1.0.0") { now }.apply {
        kdf = Kdf(8 * 1024, 1, 1)
        zone = this@FolderBackupRepositoryTest.zone
    }
    private val repo = DefaultFolderBackupRepository(folder, backupFile, exports, archive, device, settings, secrets) { now }.also { it.zone = zone }

    /** A folder and a backup password: what every automatic backup needs. */
    private suspend fun chosen() {
        assertThat(repo.chooseFolder(DirFolder.TREE)).isNull()
        repo.setPassword(PASSWORD)
    }

    private suspend fun encryptedBackup(password: String): ByteArray = ByteArrayOutputStream().also { backupFile.write(it, password.toCharArray()) }.toByteArray()

    private fun names() = folder.list(DirFolder.TREE).map { it.name }

    @Test fun backupWritesAForkbookFileAndRemembersIt() = runTest {
        chosen()
        assertThat(repo.backupNow()).isNull()
        val files = folder.list(DirFolder.TREE)
        assertThat(files.map { it.name }).containsExactly(NEW)
        val status = repo.status.first()
        assertThat(status.folderName).isEqualTo("Backups")
        assertThat(status.last?.name).isEqualTo(NEW)
        assertThat(status.last?.place).isEqualTo("Backups")
        assertThat(status.last?.sizeBytes).isEqualTo(files.single().sizeBytes)
        // Always encrypted with the backup password.
        assertThat(folder.openInput(files.single().uri).use { backupFile.open(it, null) }).isEqualTo(OpenedBackupFile.NeedsPassword)
        val opened = folder.openInput(files.single().uri).use { backupFile.open(it, PASSWORD.toCharArray()) }
        assertThat(opened).isInstanceOf(OpenedBackupFile.Ok::class.java)
    }

    @Test fun simpleKeepsFiveAndNeverTouchesOtherFiles() = runTest {
        chosen()
        repeat(10) { folder.put("2026-10-${"%02d".format(it + 1)}_0000_forkbook-backup.forkbook", modified = it + 1L) }
        folder.put("holiday.jpg", modified = 0)
        folder.put("2026-10-19_0300_forkcast-backup.forkcast", modified = 0)
        repo.updateSettings { it.copy(retention = RetentionPreset.SIMPLE) }
        assertThat(repo.backupNow()).isNull()
        assertThat(names()).containsExactly(
            NEW,
            "2026-10-10_0000_forkbook-backup.forkbook",
            "2026-10-09_0000_forkbook-backup.forkbook",
            "2026-10-08_0000_forkbook-backup.forkbook",
            "2026-10-07_0000_forkbook-backup.forkbook",
            "holiday.jpg",
            // Forkcast's backups in the same folder are never Forkbook's to delete.
            "2026-10-19_0300_forkcast-backup.forkcast",
        )
    }

    @Test fun balancedKeepsSevenAndOnePerMonthForSixMonths() = runTest {
        chosen()
        // Weekly backups from January; the file times say nothing.
        var day = LocalDate.of(2026, 1, 5)
        while (day.isBefore(LocalDate.of(2026, 10, 26))) {
            folder.put("${day}_0300_forkbook-backup.forkbook", modified = 1)
            day = day.plusWeeks(1)
        }
        assertThat(repo.backupNow()).isNull()
        val kept = names()
        assertThat(kept).hasSize(11)
        assertThat(kept).contains("2026-08-31_0300_forkbook-backup.forkbook")
        assertThat(kept).contains("2026-05-25_0300_forkbook-backup.forkbook")
        assertThat(kept).doesNotContain("2026-04-27_0300_forkbook-backup.forkbook")
    }

    @Test fun nothingIsPrunedWhenTheNewBackupDoesntReadBack() = runTest {
        chosen()
        repeat(10) { folder.put("2026-10-${"%02d".format(it + 1)}_0000_forkbook-backup.forkbook", modified = it + 1L) }
        repo.updateSettings { it.copy(retention = RetentionPreset.SIMPLE) }
        exports.rejectAll = true
        assertThat(repo.backupNow()).isNull()
        assertThat(names()).hasSize(11)
    }

    @Test fun aLostFolderIsReportedAndCounted() = runTest {
        chosen()
        folder.revoked = true
        assertThat(repo.backupNow()).isEqualTo(FolderProblem.FOLDER_LOST)
        assertThat(repo.status.first().lastProblem).isEqualTo(FolderProblem.FOLDER_LOST)
        assertThat(device.state.value.backupFailures).isEqualTo(1)
        folder.revoked = false
        assertThat(repo.backupNow()).isNull()
        assertThat(repo.status.first().lastProblem).isNull()
        assertThat(device.state.value.backupFailures).isEqualTo(0)
    }

    @Test fun aFailedWriteLeavesNoHalfBackup() = runTest {
        chosen()
        folder.failWrites = true
        assertThat(repo.backupNow()).isEqualTo(FolderProblem.WRITE_FAILED)
        assertThat(folder.list(DirFolder.TREE)).isEmpty()
        assertThat(repo.status.first().last).isNull()
    }

    @Test fun noFolderNoBackup() = runTest {
        assertThat(repo.backupNow()).isEqualTo(FolderProblem.NO_FOLDER)
    }

    @Test fun noBackupWithoutAPassword() = runTest {
        assertThat(repo.chooseFolder(DirFolder.TREE)).isNull()
        assertThat(repo.backupNow()).isEqualTo(FolderProblem.PASSWORD_MISSING)
        assertThat(names()).isEmpty()
        repo.setPassword(PASSWORD)
        assertThat(repo.status.first().hasPassword).isTrue()
        assertThat(repo.backupNow()).isNull()
        // The cleanup check opens it with the saved password.
        folder.put("2026-10-01_0000_forkbook-backup.forkbook", modified = 1)
        assertThat(repo.cleanupPlan()).isInstanceOf(CleanupPlan.Ready::class.java)
    }

    @Test fun changingThePasswordReencryptsTheFolderAndNamesWhatCouldntBe() = runTest {
        chosen()
        assertThat(repo.backupNow()).isNull()
        folder.put("2026-10-19_0300_forkbook-backup.forkbook", modified = 1, bytes = encryptedBackup(PASSWORD))
        folder.put("2026-10-12_0300_forkbook-backup.forkbook", modified = 1, bytes = encryptedBackup("someone else's password"))
        folder.put("2026-10-05_0300_forkbook-backup_unencrypted.forkbook", modified = 1)
        folder.put("notes.txt", modified = 1)
        val result = repo.changePassword("a brand new password")
        assertThat(result.updated).isEqualTo(2)
        assertThat(result.failed).containsExactly("2026-10-12_0300_forkbook-backup.forkbook")
        assertThat(repo.password()).isEqualTo("a brand new password")
        // Same names; the two updated open with the new password only.
        assertThat(names()).containsExactly(
            NEW,
            "2026-10-19_0300_forkbook-backup.forkbook",
            "2026-10-12_0300_forkbook-backup.forkbook",
            "2026-10-05_0300_forkbook-backup_unencrypted.forkbook",
            "notes.txt",
        )
        for (name in listOf(NEW, "2026-10-19_0300_forkbook-backup.forkbook")) {
            assertThat(folder.openInput(name).use { backupFile.open(it, PASSWORD.toCharArray()) }).isEqualTo(OpenedBackupFile.WrongPassword)
            assertThat(folder.openInput(name).use { backupFile.open(it, "a brand new password".toCharArray()) }).isInstanceOf(OpenedBackupFile.Ok::class.java)
        }
    }

    @Test fun aLostFolderKeepsTheOldPassword() = runTest {
        chosen()
        folder.revoked = true
        val result = repo.changePassword("a brand new password")
        assertThat(result.problem).isEqualTo(FolderProblem.FOLDER_LOST)
        assertThat(repo.password()).isEqualTo(PASSWORD)
    }

    @Test fun withoutAFolderAChangeOnlyKeepsTheNewPassword() = runTest {
        repo.setPassword(PASSWORD)
        assertThat(repo.changePassword("a brand new password")).isEqualTo(ReencryptResult(0, emptyList()))
        assertThat(repo.password()).isEqualTo("a brand new password")
    }

    @Test fun removingThePasswordTurnsAutomaticBackupOff() = runTest {
        chosen()
        repo.updateSettings { it.copy(auto = true) }
        repo.removePassword()
        assertThat(repo.password()).isNull()
        assertThat(repo.status.first().settings.auto).isFalse()
        assertThat(repo.backupNow()).isEqualTo(FolderProblem.PASSWORD_MISSING)
    }

    @Test fun cleanupChecksTheNewestThenDeletesOnlyThePlannedBackups() = runTest {
        chosen()
        repeat(3) { folder.put("2026-10-0${it + 1}_0000_forkbook-backup.forkbook", modified = it + 1L) }
        assertThat(repo.backupNow()).isNull()
        val plan = repo.cleanupPlan() as CleanupPlan.Ready
        assertThat(plan.keep.name).isEqualTo(NEW)
        assertThat(plan.delete.map { it.name }).containsExactly(
            "2026-10-03_0000_forkbook-backup.forkbook",
            "2026-10-02_0000_forkbook-backup.forkbook",
            "2026-10-01_0000_forkbook-backup.forkbook",
        ).inOrder()
        // One of them disappears before the user confirms; another file arrives.
        folder.remove("2026-10-02_0000_forkbook-backup.forkbook")
        folder.put("notes.txt", modified = 9)
        val result = repo.deleteOld(plan)
        assertThat(result.deleted).isEqualTo(2)
        assertThat(result.failed).isEqualTo(0)
        assertThat(names()).containsExactly(NEW, "notes.txt")
    }

    @Test fun cleanupRefusesWhenTheNewestCantBeRestored() = runTest {
        chosen()
        folder.put("2026-10-01_0000_forkbook-backup.forkbook", modified = 1)
        folder.put("2026-10-02_0000_forkbook-backup.forkbook", modified = 2, bytes = "not a backup".toByteArray())
        val plan = repo.cleanupPlan() as CleanupPlan.LatestNotRestorable
        assertThat(plan.reason).isEqualTo(NotRestorable.UNREADABLE)
        // An older export format inside.
        exports.schemaVersion = 0
        assertThat(repo.backupNow()).isNull()
        assertThat((repo.cleanupPlan() as CleanupPlan.LatestNotRestorable).reason).isEqualTo(NotRestorable.OLD_FORMAT)
        // Another password.
        folder.put("2026-10-27_0300_forkbook-backup.forkbook", modified = 3, bytes = encryptedBackup("someone else's password"))
        assertThat((repo.cleanupPlan() as CleanupPlan.LatestNotRestorable).reason).isEqualTo(NotRestorable.PASSWORD)
        assertThat(folder.list(DirFolder.TREE)).hasSize(4)
    }

    /** After an update, the newest backup can still be the previous version's: it restores in full, so it's one to keep. */
    @Test fun aBackupFromAnEarlierVersionThatRestoresInFullCanBeTheOneKept() = runTest {
        chosen()
        folder.put("2026-10-01_0000_forkbook-backup.forkbook", modified = 1)
        exports.schemaVersion = ForkbookExport.RECIPES_FROM
        assertThat(repo.backupNow()).isNull()
        assertThat((repo.cleanupPlan() as CleanupPlan.Ready).keep.name).isEqualTo(NEW)
    }

    @Test fun choosingAnotherFolderReleasesTheOldOne() = runTest {
        chosen()
        assertThat(repo.chooseFolder("content://other/tree/2")).isNull()
        assertThat(folder.released).containsExactly(DirFolder.TREE)
        repo.forgetFolder()
        assertThat(folder.released).containsExactly(DirFolder.TREE, "content://other/tree/2")
        assertThat(repo.status.first().chosen).isFalse()
    }

    @Test fun aBackupSavedWithThePickerCountsAsTheLast() = runTest {
        repo.recordSaved(NEW, 1234)
        val last = repo.status.first().last!!
        assertThat(last.at).isEqualTo(now)
        assertThat(last.place).isNull()
        assertThat(last.sizeBytes).isEqualTo(1234)
    }

    @Test fun reminderAfterFourteenDaysWithoutABackup() = runTest {
        val day = 24L * 3600 * 1000
        device.update { it.copy(firstSeenAt = now - 15 * day) }
        assertThat(repo.notice.first()).isEqualTo(BackupNotice.REMINDER)
        repo.dismissNotice(BackupNotice.REMINDER)
        assertThat(repo.notice.first()).isNull()
        device.update { it.copy(backupReminderDismissedAt = null, lastBackup = LastBackup(now - 3 * day, "b", null, null)) }
        assertThat(repo.notice.first()).isNull()
        device.update { it.copy(lastBackup = LastBackup(now - 20 * day, "b", null, null)) }
        assertThat(repo.notice.first()).isEqualTo(BackupNotice.REMINDER)
        repo.updateSettings { it.copy(reminder = false) }
        assertThat(repo.notice.first()).isNull()
    }

    /** A folder on disk standing in for a document tree; uris are file names. */
    private class DirFolder(private val dir: File) : BackupFolder {
        var revoked = false
        var failWrites = false
        val released = mutableListOf<String>()
        private var tick = 1_000L

        fun put(name: String, modified: Long, bytes: ByteArray? = null) {
            val f = File(dir, name)
            f.writeBytes(bytes ?: validBackup)
            f.setLastModified(modified * 1000)
        }

        fun remove(name: String) = File(dir, name).delete()

        override fun keep(tree: String) = Unit

        override fun release(tree: String) {
            released += tree
        }

        override fun reachable(tree: String) = !revoked

        override fun displayName(tree: String) = "Backups"

        override fun list(tree: String): List<FolderFile> {
            if (revoked) throw FileNotFoundException()
            return dir.listFiles().orEmpty().sortedBy { it.name }.map { FolderFile(it.name, it.name, it.lastModified(), it.length()) }
        }

        override fun create(tree: String, name: String, mimeType: String): FolderFile {
            if (revoked) throw SecurityException()
            // Like document providers: a taken name gets " (1)".
            val f = generateSequence(0) { it + 1 }
                .map { n -> File(dir, if (n == 0) name else name.replace(".forkbook", " ($n).forkbook")) }
                .first { !it.exists() }
            f.writeBytes(ByteArray(0))
            // Newer than anything put() made.
            f.setLastModified(Instant.parse("2026-10-26T07:00:00Z").toEpochMilli() + tick++)
            return FolderFile(f.name, f.name, null, null)
        }

        override fun openOutput(file: String): OutputStream {
            val out = File(dir, file).outputStream()
            if (!failWrites) return out
            return object : OutputStream() {
                override fun write(b: Int) = throw IOException("disk full")

                override fun close() = out.close()
            }
        }

        override fun openInput(file: String): InputStream = File(dir, file).inputStream()

        override fun delete(file: String) = File(dir, file).delete()

        override fun rename(file: String, name: String): String? = name.takeIf { File(dir, file).renameTo(File(dir, name)) }

        companion object {
            const val TREE = "content://folder/tree/1"

            /** A current-format, unencrypted backup: a zip with forkbook.json. */
            val validBackup: ByteArray by lazy {
                val out = ByteArrayOutputStream()
                ZipOutputStream(out).use { zip ->
                    zip.putNextEntry(ZipEntry("forkbook.json"))
                    zip.write("""{"app":"Forkbook","schemaVersion":${ForkbookExport.SCHEMA_VERSION}}""".toByteArray())
                    zip.closeEntry()
                }
                out.toByteArray()
            }
        }
    }

    /** Writes an export with [schemaVersion]; reads only the version back, as Forkcast's fake does. */
    private class FakeExports : BackupRepository {
        var schemaVersion = ForkbookExport.SCHEMA_VERSION
        var rejectAll = false

        override suspend fun export() =
            ForkbookExport(schemaVersion = schemaVersion, appVersion = "1.0.0", exportedAt = "2026-10-26T07:00:00Z", timeZone = "UTC")

        override fun parse(text: String): ParsedBackup {
            val version = Regex("\"schemaVersion\":\\s*(\\d+)").find(text)?.groupValues?.get(1)?.toInt()
            if (rejectAll || version == null) return ParsedBackup.Rejected(RejectReason.UNREADABLE)
            if (version < ForkbookExport.OLDEST_IMPORTED) return ParsedBackup.Rejected(RejectReason.OLD_VERSION)
            val export = ForkbookExport(schemaVersion = version, appVersion = "1.0.0", exportedAt = "2026-10-26T07:00:00Z", timeZone = "UTC")
            return ParsedBackup.Ok(export, preview(export))
        }

        override suspend fun import(export: ForkbookExport, mode: ImportMode): ImportSummary = throw UnsupportedOperationException()

        override suspend fun coversInUse(): List<String> = emptyList()

        override suspend fun readSafetyBackup(): String? = null
    }

    private companion object {
        const val PASSWORD = "a long backup password"

        /** What the clock's backup is called (07:00 UTC is 03:00 in New York). */
        const val NEW = "2026-10-26_0300_forkbook-backup.forkbook"
    }
}
