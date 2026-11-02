package app.forkbook.core.network.ai

import app.forkbook.core.model.ProviderId
import app.forkbook.core.network.NetworkJson
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.time.Clock

/**
 * Gemini Interactions API, ported from Forkcast's `GeminiEstimator` (its AI_PROVIDERS.md §2.2). `store: false` on
 * every call: Forkbook keeps no conversation on Google's side. Text only.
 */
class GeminiProvider(
    private val http: HttpClient,
    private val apiKey: suspend () -> String?,
    private val model: String,
    /** Lowest level per model comes from the defaults file; null = the service's default. */
    private val thinkingLevel: String?,
    private val maxOutputTokens: Int = 4096,
    private val clock: Clock = Clock.systemUTC(),
    private val baseUrl: String = BASE,
    /** Per-request timeout for tasks (null = the client's); see [requestOptions]. */
    private val requestTimeoutMs: Long? = null,
) : AiProvider {
    override val providerId = ProviderId.GEMINI

    override suspend fun listModels(): Result<List<ModelInfo>> = aiResult {
        val key = key()
        val out = mutableListOf<ModelInfo>()
        var pageToken: String? = null
        do {
            val t = timedCall {
                http.get("$baseUrl/v1beta/models") {
                    auth(key)
                    parameter("pageSize", PAGE_SIZE)
                    pageToken?.let { parameter("pageToken", it) }
                }
            }
            checkStatus(t, key)
            val page = NetworkJson.decodeFromString(ModelsPage.serializer(), t.body)
            out += page.models
                .filter { m -> m.name.startsWith("models/gemini") && EXCLUDED.none { m.name.contains(it) } }
                .map { ModelInfo(it.name.removePrefix("models/"), it.displayName ?: it.name.removePrefix("models/")) }
            pageToken = page.nextPageToken?.takeIf { it.isNotBlank() }
        } while (pageToken != null)
        out
    }

    override suspend fun testConnection(): Result<ConnectionReport> = aiResult {
        val body = buildJsonObject {
            put("model", model)
            put("input", TEST_TEXT)
            putJsonObject("generation_config") {
                thinkingLevel?.let { put("thinking_level", it) }
                put("max_output_tokens", TEST_TOKENS)
            }
            put("store", false)
        }
        val t = post(body)
        val r = NetworkJson.decodeFromString(Interaction.serializer(), t.body)
        ConnectionReport(r.model ?: model, t.latencyMs)
    }

    override suspend fun <O> run(request: AiRequest<O>): Result<AiResult<O>> = aiResult {
        val t = post(requestBody(request), requestTimeoutMs, request.onSent)
        val r = NetworkJson.decodeFromString(Interaction.serializer(), t.body)
        if (r.status == "failed" || r.status == "cancelled") throw blockedOrBad(t.body)
        // Before reading the text: an answer cut off before any text still says "cut off".
        if (r.status == "incomplete") throw AiError.BadResponse(t.body, "the answer was cut off")
        // steps[].content[].text on the last model_output step (confirmed by Forkcast's live calls, 2026-10-19).
        val text = r.steps.lastOrNull { it.type == "model_output" }?.content?.firstOrNull { it.type == "text" }?.text
            ?: throw blockedOrBad(t.body)
        val parsed = request.parse(text)
        val output = (r.usage?.totalOutputTokens ?: 0) + (r.usage?.totalThoughtTokens ?: 0)
        AiResult(parsed.value, parsed.warnings, text, r.usage?.totalInputTokens, output.takeIf { r.usage != null }, t.latencyMs, r.model ?: model)
    }

    /** Visible for the privacy test (no body or health data in requests). */
    fun requestBody(request: AiRequest<*>): JsonObject = buildJsonObject {
        put("model", request.model)
        put("system_instruction", request.system)
        putJsonArray("input") {
            addJsonObject {
                put("type", "text")
                put("text", request.userText)
            }
        }
        putJsonObject("response_format") {
            put("type", "text")
            put("mime_type", "application/json")
            put("schema", request.schema)
        }
        putJsonObject("generation_config") {
            thinkingLevel?.let { put("thinking_level", it) }
            put("max_output_tokens", request.outputCap(maxOutputTokens))
        }
        put("store", false)
    }

    private suspend fun post(body: JsonObject, timeoutMs: Long? = null, onSent: (() -> Unit)? = null): Timed {
        val key = key()
        val t = timedCall {
            http.post("$baseUrl/v1beta/interactions") {
                auth(key)
                requestOptions(timeoutMs, onSent)
                contentType(ContentType.Application.Json)
                setBody(NetworkJson.encodeToString(JsonObject.serializer(), body))
            }
        }
        checkStatus(t, key)
        return t
    }

    private suspend fun key(): String = apiKey()?.takeIf { it.isNotBlank() } ?: throw AiError.InvalidKey(AiError.NO_KEY)

    /**
     * Every Gemini call sends the key in the `x-goog-api-key` header, never as `?key=` and never as a Bearer
     * token, so both key formats work: classic `AIza…` keys and the `AQ.…` keys AI Studio issues since mid-2026.
     * The key is sent exactly as saved; there is no format check.
     */
    private fun HttpRequestBuilder.auth(key: String) = header("x-goog-api-key", key)

    private fun blockedOrBad(body: String): AiError =
        if (body.contains("SAFETY") || body.contains("PROHIBITED_CONTENT") || body.contains("blocked", ignoreCase = true)) {
            AiError.ContentRefused()
        } else {
            AiError.BadResponse(body, "no text in reply")
        }

    private fun checkStatus(t: Timed, key: String) {
        val code = t.response.status.value
        if (code in HTTP_OK) return
        val err = GeminiErrors.parse(t.body)
        val status = err?.status
        val message = err?.message?.withoutKey(key)
        val reason = with(GeminiErrors) { err?.reason() }
        val reply = ProviderReply(code, reason ?: status, message)
        throw when {
            code == HTTP_TOO_MANY || status == "RESOURCE_EXHAUSTED" -> GeminiErrors.rateLimit(err, reply, clock)
            GeminiErrors.isKeyProblem(code, status, reason, message) -> AiError.InvalidKey(reply = reply)
            code == HTTP_NOT_FOUND || status == "NOT_FOUND" -> AiError.ModelNotFound(model, reply)
            code >= HTTP_SERVER -> AiError.Server(code, reply)
            else -> AiError.InvalidRequest(null, reply)
        }
    }

    @Serializable
    private data class ModelsPage(val models: List<ModelItem> = emptyList(), val nextPageToken: String? = null)

    @Serializable
    private data class ModelItem(val name: String, val displayName: String? = null)

    @Serializable
    private data class Interaction(
        val model: String? = null,
        val status: String? = null,
        val steps: List<Step> = emptyList(),
        val usage: Usage? = null,
    )

    @Serializable
    private data class Step(val type: String? = null, val content: List<Part>? = null)

    @Serializable
    private data class Part(val type: String? = null, val text: String? = null)

    @Serializable
    private data class Usage(
        @SerialName("total_input_tokens") val totalInputTokens: Int? = null,
        @SerialName("total_output_tokens") val totalOutputTokens: Int? = null,
        @SerialName("total_thought_tokens") val totalThoughtTokens: Int? = null,
    )

    companion object {
        const val BASE = "https://generativelanguage.googleapis.com"

        /** Non-chat model families the picker hides. */
        private val EXCLUDED = listOf("embedding", "tts", "-image", "live", "audio", "aqa", "robotics", "computer-use")

        private const val PAGE_SIZE = 1000
        private const val TEST_TOKENS = 256
    }
}

internal val HTTP_OK = 200..299
internal const val HTTP_UNAUTHORIZED = 401
internal const val HTTP_PAYMENT = 402
internal const val HTTP_FORBIDDEN = 403
internal const val HTTP_NOT_FOUND = 404
internal const val HTTP_TOO_MANY = 429
internal const val HTTP_SERVER = 500
internal const val HTTP_OVERLOADED = 529

/** How Google words a refusal: its error body, the key problems and the 429 details (Forkcast's GeminiEstimator). */
internal object GeminiErrors {
    /**
     * `ErrorInfo.reason` values that mean "this key can't be used here", whatever the HTTP status: an invalid
     * key, a key type the endpoint refuses (`ACCESS_TOKEN_TYPE_UNSUPPORTED`, reported for some `AQ.` keys), the
     * API not enabled on the key's project, or API restrictions on the key (`API_KEY_*_BLOCKED`).
     */
    private val KEY_REASONS = setOf("API_KEY_INVALID", "ACCESS_TOKEN_TYPE_UNSUPPORTED", "SERVICE_DISABLED", "CONSUMER_SUSPENDED")

    fun isKeyProblem(code: Int, status: String?, reason: String?, message: String?): Boolean =
        reason in KEY_REASONS || reason?.startsWith("API_KEY_") == true ||
            code == HTTP_UNAUTHORIZED || code == HTTP_FORBIDDEN || status == "PERMISSION_DENIED" || status == "UNAUTHENTICATED" ||
            message?.contains("API key", ignoreCase = true) == true

    /** Google's machine-readable cause: `reason` of the `google.rpc.ErrorInfo` detail. */
    fun ErrorBody.reason(): String? = details.orEmpty()
        .firstOrNull { it["@type"]?.jsonPrimitive?.contentOrNull?.endsWith("google.rpc.ErrorInfo") == true }
        ?.get("reason")?.jsonPrimitive?.contentOrNull

    /**
     * A 429 from Google. Its details say which quota was hit (`QuotaFailure.violations[].quotaId`) and when to try
     * again (`RetryInfo.retryDelay`, e.g. "37s").
     * - Only per-day quotas hit: out until midnight Pacific.
     * - Any per-minute quota hit, or no quota named (Google's shared free-tier capacity also answers 429): a short
     *   wait, Google's delay or 60 s. A per-minute 429 must never park the service until midnight (Forkcast owner's
     *   report, 2026-10-22), so per-minute wins when both appear.
     */
    fun rateLimit(err: ErrorBody?, reply: ProviderReply, clock: Clock): AiError {
        val details = err?.details.orEmpty()
        val quotas = details.flatMap { d ->
            (d["violations"] as? JsonArray).orEmpty().mapNotNull { v -> v.jsonObject["quotaId"]?.jsonPrimitive?.contentOrNull }
        }
        val quota = quotas.distinct().joinToString(", ").ifBlank { null }
        val delayMs = details.firstNotNullOfOrNull { it["retryDelay"]?.jsonPrimitive?.contentOrNull }
            ?.removeSuffix("s")?.toDoubleOrNull()?.let { (it * MS_PER_SECOND).toLong() }
        val daily = quotas.isNotEmpty() && quotas.all { "PerDay" in it }
        if (daily) return AiError.QuotaExhausted(QuotaWindows.nextMidnightPacific(clock.instant()).toEpochMilli(), reply = reply, quota = quota)
        return AiError.RateLimited(delayMs, reply, quota)
    }

    @Serializable
    data class ErrorEnvelope(val error: ErrorBody? = null)

    /**
     * Google sends the error as an object (models list) or, from the Interactions endpoint, as a one-element array:
     * `[{"error":{...}}]` (seen live by Forkcast, 2026-10-19). Both must parse, or the ErrorInfo reason is lost.
     */
    fun parse(body: String): ErrorBody? = runCatching {
        val root = NetworkJson.parseToJsonElement(body)
        val envelope = if (root is JsonArray) root.firstOrNull() ?: return null else root
        NetworkJson.decodeFromJsonElement(ErrorEnvelope.serializer(), envelope).error
    }.getOrNull()

    @Serializable
    data class ErrorBody(val code: Int? = null, val message: String? = null, val status: String? = null, val details: List<JsonObject>? = null)
}
