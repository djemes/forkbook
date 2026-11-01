package app.forkbook.core.data.ai

import android.content.Context
import androidx.datastore.core.DataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.secrets.SecretStore
import app.forkbook.core.data.settings.AppSettingsSerializer
import app.forkbook.core.data.settings.ConsentRepository
import app.forkbook.core.data.settings.DevicePrefs
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.model.ProviderId
import app.forkbook.core.model.TierLabel
import app.forkbook.core.network.ai.AiDefaults
import app.forkbook.core.network.ai.AiHttpClientFactory
import app.forkbook.core.network.ai.AiJson
import app.forkbook.core.network.ai.AiParsed
import app.forkbook.core.network.ai.AiProviderFactory
import app.forkbook.core.network.ai.AiTask
import com.google.crypto.tink.Aead
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.File

/** A stand-in task: the runner and repository don't care what a task asks. */
internal object TitleTask : AiTask<String, String> {
    @Serializable
    private data class Answer(val title: String = "")

    override val id = "test_title"
    override val version = "test-title-v1"
    override val system = "Return the recipe's title."
    override val schema = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") { putJsonObject("title") { put("type", "string") } }
    }

    override fun userText(input: String) = "Recipe text:\n$input"

    override fun parse(json: String): AiParsed<String> = AiParsed(AiJson.decode(Answer.serializer(), json).title)
}

/** A Gemini answer whose text is [json]. */
internal fun geminiAnswer(json: String): String =
    """{"model":"gemini-3.5-flash-lite","status":"completed",""" +
        """"steps":[{"type":"model_output","content":[{"type":"text","text":${kotlinx.serialization.json.JsonPrimitive(json)}}]}],""" +
        """"usage":{"total_input_tokens":100,"total_output_tokens":20}}"""

/**
 * The AI layer over an in-memory database and a mock network that records every request and answers with
 * [answer]. Nothing leaves the machine.
 */
internal class AiTestKit(
    private val answer: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData = {
        respond(geminiAnswer("""{"title":"Pancakes"}"""), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
    },
) {
    val context: Context = ApplicationProvider.getApplicationContext()
    val db: ForkbookDatabase = Room.inMemoryDatabaseBuilder(context, ForkbookDatabase::class.java).allowMainThreadQueries().build()
    var now = 1_793_000_000_000L // 2026-10-27
    val secretsFile = File(context.filesDir, "secrets-${System.nanoTime()}/store.bin")
    val secrets = SecretStore(secretsFile, { XorAead }, Dispatchers.Unconfined)
    val settings = SettingsRepository(DataStoreFactory.create(AppSettingsSerializer) { File(context.filesDir, "settings-ai-${System.nanoTime()}.json") })
    val defaults = AiDefaults.load()

    /** Every request that reached a "service": its host and body. */
    val sent = mutableListOf<Pair<String, String>>()
    private val http = AiHttpClientFactory.create(
        "t",
        MockEngine { request ->
            sent += request.url.host to ((request.body as? TextContent)?.text ?: "")
            answer(request)
        },
    )
    val consent = ConsentRepository(DevicePrefs(context)) { now }
    val repo = AiRepository(db.aiDao(), secrets, AiProviderFactory(http, defaults) { secrets.aiKey(it) }, defaults, settings, { now }, consent)
    val runner = AiRunner(repo, db.aiDao(), settings, consent) { now }

    suspend fun add(name: String, key: String, provider: ProviderId = ProviderId.GEMINI, model: String = "gemini-3.5-flash-lite") =
        repo.saveProfile(AiProfileDraft(null, name, provider, model, null, TierLabel.FREE), key)

    fun close() = db.close()

    /** Test stand-in for the Keystore-backed AEAD (see SecretStoreTest). */
    private object XorAead : Aead {
        override fun encrypt(plaintext: ByteArray, associatedData: ByteArray) = plaintext.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()

        override fun decrypt(ciphertext: ByteArray, associatedData: ByteArray) = encrypt(ciphertext, associatedData)
    }
}
