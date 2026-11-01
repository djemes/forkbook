package app.forkbook.core.network.ai

import app.forkbook.core.model.AiProfile
import app.forkbook.core.model.ProviderId
import io.ktor.client.HttpClient

/**
 * Builds the provider for a profile at call time, as in Forkcast, so switching service is only a settings change.
 * [keyFor] reads the profile's encrypted key when a request is made.
 */
class AiProviderFactory(
    private val http: HttpClient,
    private val defaults: AiDefaults,
    private val keyFor: suspend (profileId: String) -> String?,
) {
    /** [keyOverride]: a key typed in the editor or the setup guide but not saved yet (model list, first check). */
    fun create(profile: AiProfile, model: String = profile.model, keyOverride: String? = null): AiProvider {
        val timeoutMs = MS_PER_SECOND.toLong() * defaults.requestTimeoutSec
        val key: suspend () -> String? = if (keyOverride != null) ({ keyOverride }) else ({ keyFor(profile.id) })
        val modelDefaults = defaults.models[model]
        return when (profile.provider) {
            ProviderId.CLAUDE -> ClaudeProvider(
                http, key, model,
                effort = modelDefaults?.effort ?: "low",
                maxOutputTokens = defaults.maxOutputTokens,
                requestTimeoutMs = timeoutMs,
            )
            ProviderId.GEMINI -> GeminiProvider(
                http, key, model,
                thinkingLevel = modelDefaults?.thinkingLevel,
                maxOutputTokens = defaults.maxOutputTokens,
                requestTimeoutMs = timeoutMs,
            )
            ProviderId.OPENAI_COMPAT -> OpenAiCompatProvider(
                http, key, model,
                baseUrl = profile.baseUrl ?: defaults.provider(ProviderId.OPENAI_COMPAT).defaultBaseUrl ?: DEFAULT_OPENAI,
                maxOutputTokens = defaults.maxOutputTokens,
                requestTimeoutMs = timeoutMs,
            )
        }
    }

    private companion object {
        const val DEFAULT_OPENAI = "https://api.openai.com"
    }
}
