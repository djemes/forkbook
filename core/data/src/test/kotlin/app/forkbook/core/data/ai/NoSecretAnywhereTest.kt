package app.forkbook.core.data.ai

import android.content.Context
import androidx.datastore.core.DataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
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
import java.io.File

/**
 * CLAUDE.md rule 6: a saved key appears in no file the app writes except the encrypted store. The database, the
 * settings file and the phone-only prefs are read byte by byte after keys were saved, a service was tested (and
 * failed, so its error was remembered) and an answer was kept. Backups (Phase 7) add their own case.
 */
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
}
