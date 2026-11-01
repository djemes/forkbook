package app.forkbook.core.model

import kotlinx.serialization.Serializable

/** AI services Forkbook can talk to, as in Forkcast. Stored by name, so never rename one. */
@Serializable
enum class ProviderId { CLAUDE, GEMINI, OPENAI_COMPAT }

/** What the user told us about a key's billing; the API can't report it. */
@Serializable
enum class TierLabel { FREE, PAID, UNKNOWN }

/**
 * One entry in the "Use in this order" list (SET-3). The API key is stored separately, encrypted, under
 * [id]; it is never part of this object.
 */
data class AiProfile(
    val id: String,
    val name: String,
    val provider: ProviderId,
    val model: String,
    /** OpenAI-compatible servers only, e.g. `https://openrouter.ai/api`. */
    val baseUrl: String?,
    val tierLabel: TierLabel,
    val order: Int,
    val enabled: Boolean,
    /** Set after the key was rejected; cleared when the key is changed or a test passes. */
    val needsAttention: Boolean,
    /** Epoch ms until which the chain skips this profile (its limit was reached). */
    val cooldownUntil: Long?,
)

/**
 * Who receives what an AI service is sent. Permission is asked once per recipient (CLAUDE.md rule 4): Gemini
 * and Claude by service, OpenAI-compatible servers by host, since OpenRouter and a server at home receive
 * recipes in very different places. Same ids as Forkcast.
 */
object AiRecipient {
    fun of(provider: ProviderId, baseUrl: String?): String = when (provider) {
        ProviderId.GEMINI -> "gemini"
        ProviderId.CLAUDE -> "claude"
        ProviderId.OPENAI_COMPAT -> "openai:" + host(baseUrl)
    }

    fun of(profile: AiProfile): String = of(profile.provider, profile.baseUrl)

    /** "https://OpenRouter.ai/api" → "openrouter.ai"; a URL without a scheme still works. */
    fun host(baseUrl: String?): String {
        val url = baseUrl?.trim().orEmpty()
        if (url.isEmpty()) return ""
        val withScheme = if ("://" in url) url else "https://$url"
        val host = runCatching { java.net.URI(withScheme).host }.getOrNull()
        return (host ?: url).lowercase()
    }
}
