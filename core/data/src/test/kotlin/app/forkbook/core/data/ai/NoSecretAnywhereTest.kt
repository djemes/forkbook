package app.forkbook.core.data.ai

import android.content.Context
import androidx.datastore.core.DataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.FakeAppLanguage
import app.forkbook.core.data.backup.BackupFile
import app.forkbook.core.data.backup.BackupSecrets
import app.forkbook.core.data.backup.CoverArchive
import app.forkbook.core.data.backup.Kdf
import app.forkbook.core.data.backup.RoomBackupRepository
import app.forkbook.core.data.db.AiProfileEntity
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.secrets.SecretName
import app.forkbook.core.data.secrets.SecretStore
import app.forkbook.core.data.settings.AppSettingsSerializer
import app.forkbook.core.data.settings.CheckFailure
import app.forkbook.core.data.settings.ConsentRepository
import app.forkbook.core.data.settings.DevicePrefs
import app.forkbook.core.data.settings.ProfileCheck
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.model.AiRecipient
import app.forkbook.core.model.ProviderId
import app.forkbook.core.model.TierLabel
import app.forkbook.core.network.ai.AiDefaults
import app.forkbook.core.network.ai.AiHttpClientFactory
import app.forkbook.core.network.ai.AiProviderFactory
import com.google.common.truth.Truth.assertWithMessage
import com.google.crypto.tink.Aead
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.ConscryptMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream

/**
 * CLAUDE.md rule 6: a saved key appears in no file the app writes except the encrypted store. The database, the
 * settings file and the phone-only prefs are read byte by byte after keys were saved, a service was tested (and
 * failed, so its error was remembered) and an answer was kept. Backups (Phase 7.2, owner 2026-10-31) carry the keys
 * in their `secrets.json` only: never in `forkbook.json` or the manifest, nowhere readable in an encrypted backup, and
 * never the backup password.
 */
// The JDK's own AES-GCM for the encrypted backup, as in BackupCryptoTest.
@ConscryptMode(ConscryptMode.Mode.OFF)
@RunWith(AndroidJUnit4::class)
class NoSecretAnywhereTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    // Made up; split so secret scanners don't take them for real keys.
    private val aiKey = "AQ." + "FAKE-ai-key-for-the-no-secret-test-1234"
    private val usdaKey = "FAKEUSDA" + "KEY0000000000000000000000000000"

    /** A store whose file is plain once decrypted would show the key; this one only flips bits, which the scan can't read as the key. */
    private object FlipAead : Aead {
        override fun encrypt(plaintext: ByteArray, associatedData: ByteArray) = plaintext.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()

        override fun decrypt(ciphertext: ByteArray, associatedData: ByteArray) = encrypt(ciphertext, associatedData)
    }

    @Test fun savedKeysAppearInNoOtherFile() = runTest {
        val db = Room.databaseBuilder(context, ForkbookDatabase::class.java, "no-secret.db").allowMainThreadQueries().build()
        val secrets = SecretStore(SecretStore.secretsFile(context), { FlipAead }, Dispatchers.Unconfined)
        val settings = SettingsRepository(DataStoreFactory.create(AppSettingsSerializer) { File(context.filesDir, "datastore/settings.json") })
        val consent = ConsentRepository(DevicePrefs(context)) { 1L }
        consent.allowAi(AiRecipient.of(ProviderId.GEMINI, null))
        // The service echoes the key in its error, as some do.
        val http = AiHttpClientFactory.create("t", MockEngine { respond("""{"error":{"code":400,"message":"API key not valid: $aiKey"}}""", HttpStatusCode.BadRequest) })
        val defaults = AiDefaults.load()
        val repo = AiRepository(db.aiDao(), secrets, AiProviderFactory(http, defaults) { secrets.aiKey(it) }, defaults, settings, { 1L }, consent)

        val id = repo.saveProfile(AiProfileDraft(null, "Gemini", ProviderId.GEMINI, "gemini-3.5-flash-lite", null, TierLabel.FREE), aiKey)
        secrets.set(SecretName.USDA_API_KEY, usdaKey)
        val failed = repo.test(id)
        settings.updateAi { it.copy(lastChecks = mapOf(id to ProfileCheck(ok = false, atMillis = 1L, failure = CheckFailure.KEY))) }
        assertWithMessage("the error shown on screen").that(failed.exceptionOrNull()?.message.orEmpty()).doesNotContain(aiKey)
        db.close()

        val store = SecretStore.secretsFile(context).canonicalFile
        val files = context.filesDir.parentFile!!.walkTopDown().filter { it.isFile && it.canonicalFile != store }.toList()
        assertWithMessage("files written").that(files.map { it.name }).containsAtLeast("no-secret.db", "settings.json", "${DevicePrefs.FILE}.xml")
        for (file in files) {
            val text = file.readBytes().decodeToString()
            assertWithMessage(file.path).that(text).doesNotContain(aiKey)
            assertWithMessage(file.path).that(text).doesNotContain(usdaKey)
        }
    }

    @Test fun savedKeysAppearOnlyInsideABackupsSecretsEntry() = runTest {
        val db = Room.inMemoryDatabaseBuilder(context, ForkbookDatabase::class.java).allowMainThreadQueries().build()
        val secrets = SecretStore(File(context.filesDir, "backup-secrets/store.bin"), { FlipAead }, Dispatchers.Unconfined)
        val settings = DataStoreFactory.create(AppSettingsSerializer) { File(context.filesDir, "datastore/backup-settings.json") }
        val backupPassword = "the-backup-password" + "-itself-0000"
        db.backupDao().upsertAiProfiles(
            listOf(AiProfileEntity("p1", "My AI", ProviderId.GEMINI, "m", null, TierLabel.FREE, 0, true, false, null, 1, 1)),
        )
        secrets.setAiKey("p1", aiKey)
        secrets.set(SecretName.USDA_API_KEY, usdaKey)
        secrets.set(SecretName.BACKUP_PASSWORD, backupPassword)
        val repo = RoomBackupRepository(context, db, settings, { 1L }, "1.0.0", DevicePrefs(context), FakeAppLanguage())
        val file = BackupFile(repo, CoverArchive(context), BackupSecrets(secrets), "1.0.0") { 1L }
            .also { it.kdf = Kdf(memoryKiB = 8 * 1024, iterations = 1, parallelism = 1) }

        val texts = mutableMapOf("forkbook.json from the repository" to repo.exportJson())
        var secretsEntry: String? = null
        val plain = ByteArrayOutputStream().also { file.write(it, password = null) }
        ZipInputStream(plain.toByteArray().inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.forEach { entry ->
                val text = zip.readBytes().decodeToString()
                if (entry.name == CoverArchive.SECRETS_NAME) secretsEntry = text else texts["backup: ${entry.name}"] = text
            }
        }
        val encrypted = ByteArrayOutputStream().also { file.write(it, password = backupPassword.toCharArray()) }
        texts["encrypted backup"] = encrypted.toByteArray().decodeToString()
        db.close()

        assertWithMessage("backup entries").that(texts.keys.count { it.startsWith("backup: ") }).isAtLeast(2)
        assertWithMessage("secrets.json").that(secretsEntry).contains(aiKey)
        assertWithMessage("secrets.json").that(secretsEntry).contains(usdaKey)
        assertWithMessage("secrets.json").that(secretsEntry).doesNotContain(backupPassword)
        for ((name, text) in texts) {
            for (key in listOf(aiKey, usdaKey, backupPassword)) assertWithMessage(name).that(text).doesNotContain(key)
        }
    }
}
