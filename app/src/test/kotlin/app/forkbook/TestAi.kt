package app.forkbook

import android.content.Context
import androidx.datastore.core.DataStoreFactory
import androidx.room.Room
import app.forkbook.core.data.ai.AiRepository
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.secrets.SecretStore
import app.forkbook.core.data.settings.AppSettingsSerializer
import app.forkbook.core.data.settings.ConsentRepository
import app.forkbook.core.data.settings.DevicePrefs
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.network.ai.AiDefaults
import app.forkbook.core.network.ai.AiHttpClientFactory
import app.forkbook.core.network.ai.AiProviderFactory
import com.google.crypto.tink.Aead
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import java.io.File
import java.util.UUID

/** An AiRepository over an in-memory database and a mock network (503 unless [engine] says otherwise), for view model tests: nothing leaves the machine. */
fun testAiRepository(
    context: Context,
    settings: SettingsRepository? = null,
    consent: ConsentRepository = ConsentRepository(DevicePrefs(context)) { 0L },
    engine: MockEngine = MockEngine { respond("", HttpStatusCode.ServiceUnavailable) },
): AiRepository {
    val db = Room.inMemoryDatabaseBuilder(context, ForkbookDatabase::class.java).allowMainThreadQueries().build()
    val secrets = SecretStore(File(context.filesDir, "secrets-${UUID.randomUUID()}/store.bin"), { FlipAead }, Dispatchers.Unconfined)
    val prefs = settings ?: SettingsRepository(DataStoreFactory.create(AppSettingsSerializer) { File(context.cacheDir, "settings-${UUID.randomUUID()}.json") })
    val defaults = AiDefaults.load()
    val http = AiHttpClientFactory.create("t", engine)
    return AiRepository(db.aiDao(), secrets, AiProviderFactory(http, defaults) { secrets.aiKey(it) }, defaults, prefs, { 0L }, consent)
}

/** Stands in for the Keystore-backed cipher, which can't run on the JVM. */
private object FlipAead : Aead {
    override fun encrypt(plaintext: ByteArray, associatedData: ByteArray) = plaintext.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()

    override fun decrypt(ciphertext: ByteArray, associatedData: ByteArray) = encrypt(ciphertext, associatedData)
}
