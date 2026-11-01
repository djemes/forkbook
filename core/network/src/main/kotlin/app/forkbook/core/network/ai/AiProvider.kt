package app.forkbook.core.network.ai

import app.forkbook.core.model.ProviderId

/**
 * One implementation per AI service, ported from Forkcast's `MealEstimator`. Forkcast has one kind of request
 * (a meal estimate); Forkbook has several, so a provider runs any [AiRequest] a task builds (planning/ARCHITECTURE.md
 * §6). Adding a service never touches UI or domain code: it implements this, and [AiProviderFactory] learns to
 * build it. Every call returns a [Result] whose failure is always an [AiError].
 */
interface AiProvider {
    val providerId: ProviderId

    suspend fun listModels(): Result<List<ModelInfo>>

    /** Tiny text-only call. */
    suspend fun testConnection(): Result<ConnectionReport>

    suspend fun <O> run(request: AiRequest<O>): Result<AiResult<O>>
}

/**
 * Everything a provider may see, built by a task from its input. Text only: Forkbook reads pages and photos on
 * the phone and sends words. Never add body or health data here (CLAUDE.md rule 4; AiRequestPrivacyTest
 * inspects the serialized requests).
 */
class AiRequest<O>(
    /** The task's id ("parse_recipe"), also the schema's name where a service asks for one. */
    val taskId: String,
    val system: String,
    val userText: String,
    /** The answer's JSON schema in its canonical form; [AiSchemas] adapts it per service. */
    val schema: kotlinx.serialization.json.JsonObject,
    val model: String,
    /** Reads the model's JSON. Throws [AiError.BadResponse] when the answer can't be used. */
    val parse: (String) -> AiParsed<O>,
    /** Called once the request body has been sent, so a screen can move from "Sending" to "Waiting for Gemini". */
    val onSent: (() -> Unit)? = null,
    /** The task's own answer cap, when it's smaller than the service's default. */
    val maxOutputTokens: Int? = null,
) {
    /** The cap to send: the task's, never above [default]. */
    fun outputCap(default: Int): Int = maxOutputTokens?.coerceAtMost(default) ?: default
}

/** A task's reading of an answer: the value, and anything it fixed or dropped, as codes the screen words. */
data class AiParsed<O>(val value: O, val warnings: List<String> = emptyList())

data class AiResult<O>(
    val value: O,
    val warnings: List<String>,
    val rawJson: String,
    val inputTokens: Int?,
    val outputTokens: Int?,
    val latencyMs: Long,
    val model: String,
)

data class ModelInfo(val id: String, val displayName: String)

data class ConnectionReport(val model: String, val latencyMs: Long)

/**
 * What the service actually answered when it refused a request: the HTTP status, its own error code (Google's
 * `ErrorInfo.reason` such as `ACCESS_TOKEN_TYPE_UNSUPPORTED`, else its status or error type) and its message.
 * Shown under the friendly error so the real cause is visible. The provider removes the API key from [message]
 * before building this.
 */
data class ProviderReply(val httpStatus: Int, val code: String?, val message: String?) {
    /** "HTTP 401 · ACCESS_TOKEN_TYPE_UNSUPPORTED" */
    val summary: String get() = listOfNotNull("HTTP $httpStatus", code?.takeIf { it.isNotBlank() }).joinToString(" · ")
}

/** The one error type providers report, as in Forkcast. The UI shows a specific message for each, plus [reply]. */
sealed class AiError(message: String, val reply: ProviderReply? = null) : Exception(message) {
    class InvalidKey(detail: String? = null, reply: ProviderReply? = null) : AiError(text("API key rejected", detail, reply), reply) {
        /** No key is saved for the profile: nothing was sent. */
        val missing: Boolean = detail == NO_KEY

        /** A Claude key that isn't scoped to a workspace. */
        val needsWorkspace: Boolean = detail == NEEDS_WORKSPACE
    }

    /** Short window (per-minute limit, overload). [retryAfterMs] when the service says; [quota] is which limit. */
    class RateLimited(val retryAfterMs: Long?, reply: ProviderReply? = null, val quota: String? = null) :
        AiError(text("Rate limited", quota, reply), reply)

    /** Daily quota or billing credit used up; [resetsAtMs] when known (Gemini: next midnight Pacific). */
    class QuotaExhausted(val resetsAtMs: Long?, detail: String? = null, reply: ProviderReply? = null, val quota: String? = null) :
        AiError(text("Quota used up", detail ?: quota, reply), reply)

    class ModelNotFound(val model: String, reply: ProviderReply? = null) : AiError(text("Model not found: $model", null, reply), reply)

    class ContentRefused(detail: String? = null) : AiError(text("The provider declined this request", detail, null))

    /** The service accepted the request but the output wasn't usable. */
    class BadResponse(val raw: String?, detail: String? = null) : AiError(text("Unexpected response", detail, null))

    /** 4xx we can't classify further. */
    class InvalidRequest(detail: String?, reply: ProviderReply? = null) : AiError(text("Request rejected", detail, reply), reply)

    class Network : AiError("No connection")

    class Timeout : AiError("The provider took too long")

    class Server(val code: Int, reply: ProviderReply? = null) : AiError(text("Provider error $code", null, reply), reply)

    /** The user hasn't allowed this recipient to receive recipes: nothing was sent. */
    class NoConsent : AiError("Not allowed to send to this AI service")

    companion object {
        /** Detail of [InvalidKey] when the profile has no key at all. */
        const val NO_KEY = "no key saved"

        /** Detail of [InvalidKey] for a Claude key made without a workspace. */
        const val NEEDS_WORKSPACE = "key has no workspace"

        /** "API key rejected (HTTP 401 · ACCESS_TOKEN_TYPE_UNSUPPORTED): Request had invalid…" */
        private fun text(base: String, detail: String?, reply: ProviderReply?): String {
            val head = reply?.let { "$base (${it.summary})" } ?: base
            val tail = (detail ?: reply?.message)?.takeIf { it.isNotBlank() }?.take(MESSAGE_CHARS)
            return if (tail == null) head else "$head: $tail"
        }

        private const val MESSAGE_CHARS = 200
    }
}

/**
 * Removes [key] from text a service sent back (some error messages quote the request), so a key can never
 * reach the screen, the database or a file through an error message.
 */
internal fun String.withoutKey(key: String?): String = if (key.isNullOrBlank() || key.length < MIN_KEY_CHARS) this else replace(key, "•••")

private const val MIN_KEY_CHARS = 8
