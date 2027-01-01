package app.forkbook.ui.ai

import android.content.res.Resources
import androidx.annotation.StringRes
import app.forkbook.R
import app.forkbook.core.model.ProviderId
import app.forkbook.core.network.ai.AiError

@StringRes
fun ProviderId.label(): Int = when (this) {
    ProviderId.CLAUDE -> R.string.ai_provider_claude
    ProviderId.GEMINI -> R.string.ai_provider_gemini
    ProviderId.OPENAI_COMPAT -> R.string.ai_provider_openai
}

/** Short service name for messages ("Claude rejected the API key…"). */
fun ProviderId.shortName(res: Resources): String = res.getString(
    when (this) {
        ProviderId.CLAUDE -> R.string.ai_name_claude
        ProviderId.GEMINI -> R.string.ai_name_gemini
        ProviderId.OPENAI_COMPAT -> R.string.ai_name_server
    },
)


/**
 * One specific, actionable message per error (planning/DESIGN.md §16). When the
 * provider answered, the message names its HTTP status and error code ("HTTP 401 ·
 * ACCESS_TOKEN_TYPE_UNSUPPORTED") instead of a generic "rejected"; [aiErrorDetail] adds its words.
 */
fun Resources.aiErrorMessage(error: Throwable?, provider: ProviderId?): String =
    aiErrorMessage(error, provider?.shortName(this) ?: getString(R.string.ai_name_unknown))

/**
 * The same message, naming the service as [who]: an import names the service the user set up ("Gemini 3.5 Flash-Lite").
 * [queued]: the request waits for a connection, as only an import does; anything else says to try again.
 */
@Suppress("CyclomaticComplexMethod") // One message per error type, nothing else (as in Forkcast).
fun Resources.aiErrorMessage(error: Throwable?, who: String, queued: Boolean = false): String {
    val reply = (error as? AiError)?.reply
    return when (error) {
        is AiError.InvalidKey -> when {
            // A saved error comes back from its message text.
            error.missing || error.message?.contains(AiError.NO_KEY) == true -> getString(R.string.ai_err_no_key)
            error.needsWorkspace || error.message?.contains(AiError.NEEDS_WORKSPACE) == true -> getString(R.string.setup_err_workspace)
            reply == null -> getString(R.string.ai_err_invalid_key, who)
            else -> getString(R.string.ai_err_key_status, who, reply.summary) + " " + keyHint(reply.code)
        }
        is AiError.RateLimited -> getString(R.string.ai_err_rate_limited, who)
        is AiError.QuotaExhausted -> getString(R.string.ai_err_quota, who)
        is AiError.ModelNotFound -> getString(R.string.ai_err_model, who, error.model)
        is AiError.ContentRefused -> getString(R.string.ai_err_refused, who)
        is AiError.BadResponse -> getString(R.string.ai_err_bad_response, who)
        is AiError.InvalidRequest ->
            if (reply != null) getString(R.string.ai_err_request_status, who, reply.summary)
            else getString(R.string.ai_err_request, who, error.message.orEmpty().substringAfter(": ", ""))
        is AiError.Network -> getString(if (queued) R.string.ai_err_network else R.string.ai_err_network_now)
        is AiError.Timeout -> getString(R.string.ai_err_timeout, who)
        is AiError.Server -> getString(R.string.ai_err_server, who, error.code)
        is AiError.NoConsent -> getString(R.string.ai_err_no_consent, who)
        else -> getString(R.string.ai_err_bad_response, who)
    }
}

/** The provider's own words (Google's error message), shown small under [aiErrorMessage]. */
fun aiErrorDetail(error: Throwable?): String? = (error as? AiError)?.reply?.message?.takeIf { it.isNotBlank() }?.take(300)

/** What to do about a rejected key, by the provider's error code. */
private fun Resources.keyHint(code: String?): String = getString(
    when {
        code == "ACCESS_TOKEN_TYPE_UNSUPPORTED" -> R.string.ai_err_hint_token_type
        code == "SERVICE_DISABLED" -> R.string.ai_err_hint_service_disabled
        code == "API_KEY_INVALID" || code == "authentication_error" || code == "invalid_api_key" -> R.string.ai_err_hint_key_invalid
        code != null && code.startsWith("API_KEY_") && code.endsWith("_BLOCKED") -> R.string.ai_err_hint_key_restricted
        code == "permission_error" || code == "PERMISSION_DENIED" -> R.string.ai_err_hint_permission
        else -> R.string.ai_err_hint_check_key
    },
)
