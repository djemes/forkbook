package app.forkbook.core.network.ai

import app.forkbook.core.model.ProviderId
import app.forkbook.core.network.NetworkJson
import app.forkbook.core.network.allowCleartext
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * OpenAI-compatible chat completions (OpenAI, OpenRouter, Ollama, LM Studio, vLLM), ported from Forkcast's
 * `OpenAiCompatEstimator`. Tries strict `json_schema`; if the server rejects it, retries once with `json_object`
 * and the schema pasted into the instructions.
 */
class OpenAiCompatProvider(
    private val http: HttpClient,
    private val apiKey: suspend () -> String?,
    private val model: String,
    baseUrl: String,
    private val maxOutputTokens: Int = 4096,
    private val requestTimeoutMs: Long? = null,
) : AiProvider {
    override val providerId = ProviderId.OPENAI_COMPAT

    /** Accepts "https://host", "https://host/v1" or "https://host/v1/". */
    private val root = baseUrl.trim().trimEnd('/').removeSuffix("/v1")

    override suspend fun listModels(): Result<List<ModelInfo>> = aiResult {
        val key = apiKey()
        val t = timedCall { http.get("$root/v1/models") { auth(key) } }
        checkStatus(t, key)
        NetworkJson.decodeFromString(ModelsPage.serializer(), t.body).data.map { ModelInfo(it.id, it.id) }
    }

    override suspend fun testConnection(): Result<ConnectionReport> = aiResult {
        val body = buildJsonObject {
            put("model", model)
            put("max_tokens", TEST_TOKENS)
            putJsonArray("messages") {
                addJsonObject {
                    put("role", "user")
                    put("content", TEST_TEXT)
                }
            }
        }
        val t = post(body)
        val r = NetworkJson.decodeFromString(ChatResponse.serializer(), t.body)
        ConnectionReport(r.model ?: model, t.latencyMs)
    }

    override suspend fun <O> run(request: AiRequest<O>): Result<AiResult<O>> = aiResult {
        val t = try {
            post(requestBody(request, strict = true), requestTimeoutMs, request.onSent)
        } catch (_: AiError.InvalidRequest) {
            post(requestBody(request, strict = false), requestTimeoutMs)
        }
        val r = NetworkJson.decodeFromString(ChatResponse.serializer(), t.body)
        val choice = r.choices.firstOrNull() ?: throw AiError.BadResponse(t.body, "no choices")
        if (choice.finishReason == "content_filter" || !choice.message?.refusal.isNullOrBlank()) {
            throw AiError.ContentRefused(choice.message?.refusal)
        }
        if (choice.finishReason == "length") throw AiError.BadResponse(t.body, "the answer was cut off")
        val text = choice.message?.content ?: throw AiError.BadResponse(t.body, "no text in reply")
        val parsed = request.parse(text)
        AiResult(parsed.value, parsed.warnings, text, r.usage?.promptTokens, r.usage?.completionTokens, t.latencyMs, r.model ?: model)
    }

    /** Visible for the privacy test (no body or health data in requests). */
    fun requestBody(request: AiRequest<*>, strict: Boolean = true): JsonObject = buildJsonObject {
        put("model", request.model)
        put("max_tokens", request.outputCap(maxOutputTokens))
        val system = if (strict) request.system else request.system + "\n\nReturn JSON matching this JSON Schema:\n" + request.schema
        putJsonArray("messages") {
            addJsonObject {
                put("role", "system")
                put("content", system)
            }
            addJsonObject {
                put("role", "user")
                put("content", request.userText)
            }
        }
        putJsonObject("response_format") {
            if (strict) {
                put("type", "json_schema")
                putJsonObject("json_schema") {
                    put("name", request.taskId)
                    put("strict", true)
                    put("schema", AiSchemas.openAiStrict(request.schema))
                }
            } else {
                put("type", "json_object")
            }
        }
    }

    private suspend fun post(body: JsonObject, timeoutMs: Long? = null, onSent: (() -> Unit)? = null): Timed {
        val key = apiKey()
        val t = timedCall {
            http.post("$root/v1/chat/completions") {
                auth(key)
                requestOptions(timeoutMs, onSent)
                contentType(ContentType.Application.Json)
                setBody(NetworkJson.encodeToString(JsonObject.serializer(), body))
            }
        }
        checkStatus(t, key)
        return t
    }

    /** Local servers (Ollama, LM Studio) often need no key, and may be plain http (the editor warns). */
    private fun HttpRequestBuilder.auth(key: String?) {
        allowCleartext()
        if (!key.isNullOrBlank()) header("Authorization", "Bearer $key")
    }

    private fun checkStatus(t: Timed, key: String?) {
        val code = t.response.status.value
        if (code in HTTP_OK) return
        val err = runCatching { NetworkJson.decodeFromString(ErrorEnvelope.serializer(), t.body).error }.getOrNull()
        val message = err?.message?.withoutKey(key)
        val reply = ProviderReply(code, err?.code ?: err?.type, message)
        throw when {
            code == HTTP_UNAUTHORIZED || code == HTTP_FORBIDDEN -> AiError.InvalidKey(reply = reply)
            code == HTTP_NOT_FOUND -> AiError.ModelNotFound(model, reply)
            code == HTTP_TOO_MANY && (err?.code == "insufficient_quota" || err?.type == "insufficient_quota") -> AiError.QuotaExhausted(null, reply = reply)
            code == HTTP_TOO_MANY -> AiError.RateLimited(t.response.retryAfterMs(), reply)
            code >= HTTP_SERVER -> AiError.Server(code, reply)
            else -> AiError.InvalidRequest(null, reply)
        }
    }

    @Serializable
    private data class ModelsPage(val data: List<ModelItem> = emptyList())

    @Serializable
    private data class ModelItem(val id: String)

    @Serializable
    private data class ChatResponse(val model: String? = null, val choices: List<Choice> = emptyList(), val usage: Usage? = null)

    @Serializable
    private data class Choice(val message: Message? = null, @SerialName("finish_reason") val finishReason: String? = null)

    @Serializable
    private data class Message(val content: String? = null, val refusal: String? = null)

    @Serializable
    private data class Usage(
        @SerialName("prompt_tokens") val promptTokens: Int? = null,
        @SerialName("completion_tokens") val completionTokens: Int? = null,
    )

    @Serializable
    private data class ErrorEnvelope(val error: ErrorBody? = null)

    @Serializable
    private data class ErrorBody(val message: String? = null, val type: String? = null, val code: String? = null)

    private companion object {
        const val TEST_TOKENS = 16
    }
}
