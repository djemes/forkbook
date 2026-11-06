package app.forkbook.ui.backup

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.backup.BackupCounts
import app.forkbook.core.data.backup.BackupCrypto
import app.forkbook.core.data.backup.BackupFile
import app.forkbook.core.data.backup.BackupPreview
import app.forkbook.core.data.backup.BackupRepository
import app.forkbook.core.data.backup.BackupSecrets
import app.forkbook.core.data.backup.CoverArchive
import app.forkbook.core.data.backup.ForkbookExport
import app.forkbook.core.data.backup.ImportMode
import app.forkbook.core.data.backup.ImportSummary
import app.forkbook.core.data.backup.Kdf
import app.forkbook.core.data.backup.ParsedBackup
import app.forkbook.core.data.backup.RejectReason
import app.forkbook.core.data.secrets.SecretStore
import app.forkbook.core.data.backup.folder.FolderProblem
import app.forkbook.testing.FakeFolderBackupRepository
import com.google.common.truth.Truth.assertThat
import com.google.crypto.tink.Aead
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
// The JDK's own AES-GCM for password-protected backups (see core:data BackupCryptoTest).
@ConscryptMode(ConscryptMode.Mode.OFF)
@RunWith(AndroidJUnit4::class)
class BackupViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val backups = FakeBackupRepository()
    private val documents = FakeDocumentIo()
    private val status = FakeFolderBackupRepository()
    private val now = Instant.parse("2026-10-18T16:05:00Z").toEpochMilli()
    private val uri: Uri = Uri.parse("content://test/file")
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val archive = CoverArchive(context)

    @get:Rule val tmp = TemporaryFolder()
    private val store by lazy { SecretStore(File(tmp.root, "store.bin"), { PlainAead }, Dispatchers.Unconfined) }
    private val secrets by lazy { BackupSecrets(store) }
    private val file by lazy {
        BackupFile(backups, archive, secrets, "1.0.0") { now }.apply {
            kdf = Kdf(8 * 1024, 1, 1)
            zone = ZoneId.of("America/New_York")
        }
    }

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    /** A backup zip whose export JSON is [json] (the fake repository parses these tokens). */
    private suspend fun backupOf(json: String): ByteArray =
        ByteArrayOutputStream().also { archive.write(it, json, manifest = null, secrets = null, coverPaths = emptyList()) }.toByteArray()

    private var current: BackupViewModel? = null

    private val shares = BackupShares(context).also { it.uriFor = Uri::fromFile }

    private fun vm() = BackupViewModel(backups, documents, archive, file, status, secrets, shares).also { current = it }

    /** Like advanceUntilIdle, also waiting out BackupFile's and CoverArchive's work on Dispatchers.IO. */
    private fun TestScope.settle() {
        val deadline = System.currentTimeMillis() + 10_000
        while (true) {
            advanceUntilIdle()
            if (current?.state?.value?.busy != true) return
            check(System.currentTimeMillis() < deadline) { "still busy" }
            Thread.sleep(5)
        }
    }

    @Test fun fileNamesUseLocalTime() {
        val vm = vm()
        assertThat(vm.suggestedName()).isEqualTo("2026-10-18_1205_forkbook-backup.forkbook")
        assertThat(vm.suggestedName(SaveMode.UNENCRYPTED)).isEqualTo("2026-10-18_1205_forkbook-backup_unencrypted.forkbook")
    }

    @Test fun backUpNowAsksWhereThenWritesEncrypted() = runTest(dispatcher) {
        status.setPassword(PASSWORD)
        val vm = vm()
        vm.onEvent(BackupEvent.BackUpNow)
        settle()
        assertThat(vm.state.value.pickBackupFile).isEqualTo(SaveMode.ENCRYPTED)
        val target = Uri.parse("content://test/2026-10-18_1205_forkbook-backup.forkbook")
        vm.onEvent(BackupEvent.SaveTo(target))
        settle()
        assertThat(vm.state.value.pickBackupFile).isNull()
        assertThat(vm.state.value.notice).isEqualTo(BackupNotice.Saved)
        val bytes = documents.writtenBytes.getValue(target)
        assertThat(BackupCrypto.isEncrypted(bytes)).isTrue()
        assertThat(status.saved).containsExactly("2026-10-18_1205_forkbook-backup.forkbook" to bytes.size.toLong())
    }

    @Test fun aFailedSaveSaysSoAndRecordsNothing() = runTest(dispatcher) {
        status.setPassword(PASSWORD)
        documents.failWrites = true
        val vm = vm()
        vm.onEvent(BackupEvent.BackUpNow)
        settle()
        vm.onEvent(BackupEvent.SaveTo(uri))
        settle()
        assertThat(vm.state.value.notice).isEqualTo(BackupNotice.SaveFailed)
        assertThat(status.saved).isEmpty()
    }

    @Test fun backUpNowWithAFolderWritesThere() = runTest(dispatcher) {
        status.setPassword(PASSWORD)
        status.chooseFolder("content://tree/1")
        val vm = vm()
        vm.onEvent(BackupEvent.BackUpNow)
        settle()
        assertThat(status.backups).isEqualTo(1)
        assertThat(vm.state.value.pickBackupFile).isNull()
        assertThat(vm.state.value.notice).isEqualTo(BackupNotice.Folder(null))
    }

    @Test fun backUpNowToALostFolderSaysWhy() = runTest(dispatcher) {
        status.setPassword(PASSWORD)
        status.chooseFolder("content://tree/1")
        status.problem = FolderProblem.FOLDER_LOST
        val vm = vm()
        vm.onEvent(BackupEvent.BackUpNow)
        settle()
        assertThat(vm.state.value.notice).isEqualTo(BackupNotice.Folder(FolderProblem.FOLDER_LOST))
    }

    @Test fun theUnencryptedCopyWarnsFirstAndIsReadable() = runTest(dispatcher) {
        val vm = vm()
        vm.onEvent(BackupEvent.AskUnencrypted)
        assertThat(vm.state.value.dialog).isEqualTo(BackupDialog.UnencryptedWarning)
        // The screen asks for the phone's unlock, then confirms.
        vm.onEvent(BackupEvent.UnencryptedConfirmed)
        assertThat(vm.state.value.pickBackupFile).isEqualTo(SaveMode.UNENCRYPTED)
        vm.onEvent(BackupEvent.SaveTo(uri))
        settle()
        assertThat(BackupCrypto.isEncrypted(documents.writtenBytes.getValue(uri))).isFalse()
    }

    @Test fun aCanceledPickerSavesNothing() = runTest(dispatcher) {
        status.setPassword(PASSWORD)
        val vm = vm()
        vm.onEvent(BackupEvent.BackUpNow)
        settle()
        vm.onEvent(BackupEvent.SaveTo(null))
        settle()
        assertThat(documents.writtenBytes).isEmpty()
        assertThat(vm.state.value.pickBackupFile).isNull()
    }

    @Test fun backUpAndShareWritesAnEncryptedFileToShare() = runTest(dispatcher) {
        status.setPassword(PASSWORD)
        val vm = vm()
        vm.onEvent(BackupEvent.BackUpAndShare)
        settle()
        val shared = vm.state.value.share
        assertThat(shared).isNotNull()
        val written = File(context.cacheDir, "${BackupShares.DIR}/2026-10-18_1205_forkbook-backup.forkbook")
        assertThat(BackupCrypto.isEncrypted(written.readBytes())).isTrue()
        assertThat(status.saved.single().first).isEqualTo(written.name)
        vm.onEvent(BackupEvent.Shared)
        assertThat(vm.state.value.share).isNull()
    }

    @Test fun keysComeBackAndThePasswordCanBeKept() = runTest(dispatcher) {
        // Made on the "old phone": a key and the backup password.
        store.setAiKey("p1", "sk-old-phone-key")
        status.setPassword(PASSWORD)
        val vm = vm()
        vm.onEvent(BackupEvent.BackUpNow)
        settle()
        vm.onEvent(BackupEvent.SaveTo(uri))
        settle()
        documents.fileBytes[uri] = documents.writtenBytes.getValue(uri)
        // The "new phone": no keys, no backup password.
        store.setAiKey("p1", null)
        status.removePassword()
        vm.onEvent(BackupEvent.Open(uri))
        settle()
        vm.onEvent(BackupEvent.Unlock(PASSWORD))
        settle()
        assertThat((vm.state.value.dialog as BackupDialog.Preview).keys).isEqualTo(1)
        vm.onEvent(BackupEvent.Merge)
        settle()
        assertThat(vm.state.value.dialog).isInstanceOf(BackupDialog.Done::class.java)
        assertThat(store.aiKey("p1")).isEqualTo("sk-old-phone-key")
        vm.onEvent(BackupEvent.DismissDialog)
        assertThat(vm.state.value.dialog).isEqualTo(BackupDialog.KeepPassword)
        vm.onEvent(BackupEvent.KeepPassword)
        settle()
        assertThat(status.password()).isEqualTo(PASSWORD)
    }

    @Test fun aProtectedBackupAsksForItsPassword() = runTest(dispatcher) {
        status.setPassword(PASSWORD)
        val vm = vm()
        vm.onEvent(BackupEvent.BackUpNow)
        settle()
        vm.onEvent(BackupEvent.SaveTo(uri))
        settle()
        documents.fileBytes[uri] = documents.writtenBytes.getValue(uri)

        vm.onEvent(BackupEvent.Open(uri))
        settle()
        assertThat(vm.state.value.dialog).isEqualTo(BackupDialog.Password(wrong = false))
        vm.onEvent(BackupEvent.Unlock("not the password"))
        settle()
        assertThat(vm.state.value.dialog).isEqualTo(BackupDialog.Password(wrong = true))
        vm.onEvent(BackupEvent.Unlock(PASSWORD))
        settle()
        assertThat(vm.state.value.dialog).isEqualTo(BackupDialog.Preview(FakeBackupRepository.PREVIEW, isSafetyBackup = false))
    }

    @Test fun openShowsPreviewThenMerges() = runTest(dispatcher) {
        documents.fileBytes[uri] = backupOf("good")
        val vm = vm()
        vm.onEvent(BackupEvent.Open(uri))
        settle()
        assertThat(vm.state.value.dialog).isEqualTo(BackupDialog.Preview(FakeBackupRepository.PREVIEW, isSafetyBackup = false))
        assertThat(backups.imports).isEmpty()

        vm.onEvent(BackupEvent.Merge)
        settle()
        assertThat(backups.imports).containsExactly(ImportMode.MERGE)
        assertThat(vm.state.value.dialog).isEqualTo(BackupDialog.Done(ImportSummary(ImportMode.MERGE, 3, 1, 2)))
    }

    /** Android 13 and later recreate the activity for a new language themselves. */
    @Test fun aRestoredLanguageNeedsNoRecreateOnAndroid13AndLater() = runTest(dispatcher) {
        assertThat(replaceChangingTheLanguage().state.value.recreateForLanguage).isFalse()
    }

    @Config(sdk = [32])
    @Test fun beforeAndroid13ARestoredLanguageRecreatesTheScreenOnce() = runTest(dispatcher) {
        val vm = replaceChangingTheLanguage()
        assertThat(vm.state.value.recreateForLanguage).isTrue()
        vm.onEvent(BackupEvent.LanguageShown)
        assertThat(vm.state.value.recreateForLanguage).isFalse()
        assertThat(vm.state.value.dialog).isInstanceOf(BackupDialog.Done::class.java)
    }

    private suspend fun TestScope.replaceChangingTheLanguage(): BackupViewModel {
        backups.languageChanged = true
        documents.fileBytes[uri] = backupOf("good")
        val vm = vm()
        vm.onEvent(BackupEvent.Open(uri))
        settle()
        vm.onEvent(BackupEvent.Replace)
        settle()
        return vm
    }

    @Test fun replaceNeedsConfirmationAndOffersUndo() = runTest(dispatcher) {
        documents.fileBytes[uri] = backupOf("good")
        val vm = vm()
        settle()
        assertThat(vm.state.value.hasSafetyBackup).isFalse()

        vm.onEvent(BackupEvent.Open(uri))
        settle()
        vm.onEvent(BackupEvent.AskReplace)
        assertThat(vm.state.value.dialog).isEqualTo(BackupDialog.ConfirmReplace)
        assertThat(backups.imports).isEmpty()

        vm.onEvent(BackupEvent.Replace)
        settle()
        assertThat(backups.imports).containsExactly(ImportMode.REPLACE)
        assertThat(vm.state.value.hasSafetyBackup).isTrue()

        vm.onEvent(BackupEvent.DismissDialog)
        vm.onEvent(BackupEvent.OpenSafetyBackup)
        settle()
        assertThat(vm.state.value.dialog).isEqualTo(BackupDialog.Preview(FakeBackupRepository.PREVIEW, isSafetyBackup = true))
    }

    @Test fun cancelDropsThePendingFile() = runTest(dispatcher) {
        documents.fileBytes[uri] = backupOf("good")
        val vm = vm()
        vm.onEvent(BackupEvent.Open(uri))
        settle()
        vm.onEvent(BackupEvent.DismissDialog)
        vm.onEvent(BackupEvent.Merge)
        settle()
        assertThat(backups.imports).isEmpty()
        assertThat(vm.state.value.dialog).isNull()
    }

    @Test fun refusalsAndFailuresBecomeDialogsAndChangeNothing() = runTest(dispatcher) {
        val vm = vm()
        documents.fileBytes[uri] = backupOf("newer")
        vm.onEvent(BackupEvent.Open(uri))
        settle()
        assertThat(vm.state.value.dialog).isEqualTo(BackupDialog.Rejected(RejectReason.NEWER_VERSION))

        // A damaged zip.
        documents.fileBytes[uri] = byteArrayOf(0x50, 0x4b, 3, 4, 9, 9, 9)
        vm.onEvent(BackupEvent.Open(uri))
        settle()
        assertThat(vm.state.value.dialog).isEqualTo(BackupDialog.ReadFailed)
        documents.fileBytes.clear()

        vm.onEvent(BackupEvent.Open(Uri.parse("content://test/missing")))
        settle()
        assertThat(vm.state.value.dialog).isEqualTo(BackupDialog.ReadFailed)

        documents.fileBytes[uri] = backupOf("good")
        backups.failImport = true
        vm.onEvent(BackupEvent.Open(uri))
        settle()
        vm.onEvent(BackupEvent.Merge)
        settle()
        assertThat(vm.state.value.dialog).isEqualTo(BackupDialog.RestoreFailed)
        assertThat(vm.state.value.busy).isFalse()
        assertThat(backups.imports).isEmpty()
    }

    private companion object {
        const val PASSWORD = "a long backup password"
    }
}

private object PlainAead : Aead {
    override fun encrypt(plaintext: ByteArray, associatedData: ByteArray) = plaintext.reversedArray()

    override fun decrypt(ciphertext: ByteArray, associatedData: ByteArray) = ciphertext.reversedArray()
}

/** Files are plain strings: "good" and real exports parse, "newer" is refused, anything else is unreadable. */
internal class FakeBackupRepository : BackupRepository {
    val imports = mutableListOf<ImportMode>()
    var safetyBackup: String? = null
    var failImport = false
    var languageChanged = false

    override suspend fun export() = EXPORT

    override fun parse(text: String): ParsedBackup = when {
        text == "good" || text.contains("\"app\": \"Forkbook\"") -> ParsedBackup.Ok(EXPORT, PREVIEW)
        text == "newer" -> ParsedBackup.Rejected(RejectReason.NEWER_VERSION)
        else -> ParsedBackup.Rejected(RejectReason.UNREADABLE)
    }

    override suspend fun import(export: ForkbookExport, mode: ImportMode): ImportSummary {
        if (failImport) throw IllegalStateException("disk full")
        imports += mode
        if (mode == ImportMode.REPLACE) safetyBackup = "good"
        return ImportSummary(mode, added = 3, updated = 1, unchanged = 2, languageChanged = languageChanged)
    }

    override suspend fun coversInUse(): List<String> = emptyList()

    override suspend fun readSafetyBackup() = safetyBackup

    companion object {
        val EXPORT = ForkbookExport(appVersion = "1.0.0", exportedAt = "2026-10-18T16:00:00Z", timeZone = "UTC")
        val PREVIEW = BackupPreview(exportedAt = null, appVersion = "1.0.0", counts = BackupCounts(recipes = 42, shoppingItems = 6, aiServices = 2))
    }
}

internal class FakeDocumentIo : DocumentIo {
    var failWrites = false
    val writtenBytes = mutableMapOf<Uri, ByteArray>()
    val fileBytes = mutableMapOf<Uri, ByteArray>()

    override suspend fun writeStream(uri: Uri, block: suspend (OutputStream) -> Unit) {
        if (failWrites) throw IOException("read-only")
        val out = ByteArrayOutputStream()
        block(out)
        writtenBytes[uri] = out.toByteArray()
    }

    override suspend fun <T> readStream(uri: Uri, block: suspend (InputStream) -> T): T =
        block(fileBytes[uri]?.inputStream() ?: throw IOException("missing"))

    override suspend fun displayName(uri: Uri): String? = uri.lastPathSegment
}
