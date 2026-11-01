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
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Anthropic Messages API, ported from Forkcast's `ClaudeEstimator` (its AI_PROVIDERS.md §2.1): JSON through
 * `output_config.format`, adaptive thinking with an explicit `effort`. No `tool_choice` forcing, `budget_tokens`,
 * `temperature` or prefill, which current models refuse. Text only.
 */
class ClaudeProvider(
    private val http: HttpClient,
    private val apiKey: suspend () -> String?,
    private val model: String,
    private val effort: String = "low",
    private val maxOutputTokens: Int = 4096,
    private val baseUrl: String = BASE,
    private val requestTimeoutMs: Long? = null,
) : AiProvider {
    override val providerId = ProviderId.CLAUDE

    override suspend fun listModels(): Result<List<ModelInfo>> = aiResult {
        val key = key()
        val t = timedCall {
            http.get("$baseUrl/v1/models") {
                auth(key)
                parameter("limit", PAGE_SIZE)
            }
        }
        checkStatus(t, key)
        NetworkJson.decodeFromString(ModelsPage.serializer(), t.body).data.map { ModelInfo(it.id, it.displayName ?: it.id) }
    }

    override suspend fun testConnection(): Result<ConnectionReport> = aiResult {
        val body = buildJsonObject {
            put("model", model)
            put("max_tokens", TEST_TOKENS)
            putJsonObject("output_config") { put("effort", "low") }
            putJsonArray("messages") {
                addJsonObject {
                    put("role", "user")
                    put("content", TEST_TEXT)
                }
            }
        }
        val t = post(body)
        val r = NetworkJson.decodeFromString(MessageResponse.serializer(), t.body)
        ConnectionReport(r.model ?: model, t.latencyMs)
    }

    override suspend fun <O> run(request: AiRequest<O>): Result<AiResult<O>> = aiResult {
        val t = post(requestBody(request), requestTimeoutMs, request.onSent)
        val r = NetworkJson.decodeFromString(MessageResponse.serializer(), t.body)
        when (r.stopReason) {
            "refusal" -> throw AiError.ContentRefused(r.stopDetails?.get("explanation")?.jsonPrimitive?.content)
            "max_tokens" -> throw AiError.BadResponse(t.body, "the answer was cut off")
        }
        val text = r.content.firstOrNull { it.type == "text" }?.text ?: throw AiError.BadResponse(t.body, "no text in reply")
        val parsed = request.parse(text)
        AiResult(parsed.value, parsed.warnings, text, r.usage?.inputTokens, r.usage?.outputTokens, t.latencyMs, r.model ?: model)
    }

    /** Visible for the privacy test (no body or health data in requests). */
    fun requestBody(request: AiRequest<*>): JsonObject = buildJsonObject {
        put("model", request.model)
        put("max_tokens", request.outputCap(maxOutputTokens))
        put("system", request.system)
        putJsonObject("output_config") {
            put("effort", effort)
            putJsonObject("format") {
                put("type", "json_schema")
                put("schema", AiSchemas.claude(request.schema))
            }
        }
        putJsonArray("messages") {
            addJsonObject {
                put("role", "user")
                putJsonArray("content") {
                    addJsonObject {
                        put("type", "text")
                        put("text", request.userText)
                    }
                }
            }
        }
    }

    private suspend fun post(body: JsonObject, timeoutMs: Long? = null, onSent: (() -> Unit)? = null): Timed {
        val key = key()
        val t = timedCall {
            http.post("$baseUrl/v1/messages") {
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

    private fun HttpRequestBuilder.auth(key: String) {
        header("x-api-key", key)
        header("anthropic-version", API_VERSION)
    }

    @Suppress("CyclomaticComplexMethod") // One branch per documented error type, nothing else (as in Forkcast).
    private fun checkStatus(t: Timed, key: String) {
        val code = t.response.status.value
        if (code in HTTP_OK) return
        val err = runCatching { NetworkJson.decodeFromString(ErrorEnvelope.serializer(), t.body).error }.getOrNull()
        val type = err?.type
        val message = err?.message?.withoutKey(key)
        val reply = ProviderReply(code, type, message)
        throw when {
            code == HTTP_UNAUTHORIZED || type == "authentication_error" || code == HTTP_FORBIDDEN || type == "permission_error" ->
                AiError.InvalidKey(reply = reply)
            code == HTTP_PAYMENT || type == "billing_error" -> AiError.QuotaExhausted(null, reply = reply)
            code == HTTP_NOT_FOUND || type == "not_found_error" -> AiError.ModelNotFound(model, reply)
            code == HTTP_TOO_MANY || type == "rate_limit_error" -> AiError.RateLimited(t.response.retryAfterMs(), reply)
            code == HTTP_OVERLOADED || type == "overloaded_error" || code >= HTTP_SERVER -> AiError.Server(code, reply)
            message?.contains("credit balance", ignoreCase = true) == true -> AiError.QuotaExhausted(null, reply = reply)
            // A key made without a workspace needs a header Forkbook doesn't send: the fix is a key made for one (Forkcast, 2026-10-25).
            message?.contains("anthropic-workspace-id", ignoreCase = true) == true -> AiError.InvalidKey(AiError.NEEDS_WORKSPACE, reply)
            else -> AiError.InvalidRequest(null, reply)
        }
    }

    @Serializable
    private data class ModelsPage(val data: List<ModelItem> = emptyList())

    @Serializable
    private data class ModelItem(val id: String, @SerialName("display_name") val displayName: String? = null)

    @Serializable
    private data class MessageResponse(
        val model: String? = null,
        val content: List<ContentBlock> = emptyList(),
        @SerialName("stop_reason") val stopReason: String? = null,
        @SerialName("stop_details") val stopDetails: JsonObject? = null,
        val usage: Usage? = null,
    )

    @Serializable
    private data class ContentBlock(val type: String, val text: String? = null)

    @Serializable
    private data class Usage(
        @SerialName("input_tokens") val inputTokens: Int? = null,
        @SerialName("output_tokens") val outputTokens: Int? = null,
    )

    @Serializable
    private data class ErrorEnvelope(val error: ErrorBody? = null)

    @Serializable
    private data class ErrorBody(val type: String? = null, val message: String? = null)

    companion object {
        const val BASE = "https://api.anthropic.com"
        const val API_VERSION = "2023-06-01"
        private const val PAGE_SIZE = 1000
        private const val TEST_TOKENS = 256
    }
}
