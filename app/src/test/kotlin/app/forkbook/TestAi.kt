package app.forkbook

import android.content.Context
import androidx.datastore.core.DataStoreFactory
import androidx.room.Room
import app.forkbook.core.data.ai.AiRepository
import app.forkbook.core.data.ai.AiRun
import app.forkbook.core.data.ai.AiTasks
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.secrets.SecretStore
import app.forkbook.core.data.settings.AppSettingsSerializer
import app.forkbook.core.data.settings.ConsentRepository
import app.forkbook.core.data.settings.DevicePrefs
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.model.AiProfile
import app.forkbook.core.network.ai.AiChain
import app.forkbook.core.network.ai.AiDefaults
import app.forkbook.core.network.ai.AiHttpClientFactory
import app.forkbook.core.network.ai.AiProviderFactory
import app.forkbook.core.network.ai.AiTask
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

/** No AI service set up: the app as most people start with it. Nothing is ever sent. */
object NoAi : AiTasks {
    override suspend fun available() = false

    override suspend fun <I, O> run(
        task: AiTask<I, O>,
        input: I,
        only: String?,
        ignoreCooldown: Boolean,
        onAttempt: suspend (AiProfile) -> Unit,
        onResult: suspend (AiChain.Attempt) -> Unit,
        onSent: (() -> Unit)?,
    ): AiRun<O> = AiRun.NotSetUp
}

/** Stands in for the Keystore-backed cipher, which can't run on the JVM. */
private object FlipAead : Aead {
    override fun encrypt(plaintext: ByteArray, associatedData: ByteArray) = plaintext.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()

    override fun decrypt(ciphertext: ByteArray, associatedData: ByteArray) = encrypt(ciphertext, associatedData)
}
