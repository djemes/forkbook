package app.forkbook.core.data.ai

import app.forkbook.core.model.AiProfile
import app.forkbook.core.model.AttemptRecord
import app.forkbook.core.network.ai.AiChain
import app.forkbook.core.network.ai.AiError
import app.forkbook.core.network.ai.AiTask

/** Runs AI tasks: [AiRunner] in the app, a stand-in in the queue's tests. */
interface AiTasks {
    /** Whether a task could run now: AI help is on and a service is set up. */
    suspend fun available(): Boolean

    /** [only] is "Try with another service"; [ignoreCooldown] is "Retry now". */
    @Suppress("LongParameterList") // AiChain.run's options, passed through.
    suspend fun <I, O> run(
        task: AiTask<I, O>,
        input: I,
        only: String? = null,
        ignoreCooldown: Boolean = false,
        onAttempt: suspend (AiProfile) -> Unit = {},
        onResult: suspend (AiChain.Attempt) -> Unit = {},
        onSent: (() -> Unit)? = null,
    ): AiRun<O>
}

/** Error codes stored with an import, so the screen can word them later. Forkcast's `AiErrorCodes`. */
object AiErrorCodes {
    /** Nothing could be tried: every service is off or has a rejected key. */
    const val NO_SERVICE = "NoService"
    const val QUOTA = "QuotaExhausted"
    const val RATE_LIMITED = "RateLimited"
    const val NETWORK = "Network"
    const val INVALID_KEY = "InvalidKey"

    /**
     * Explicit names, not `e::class.simpleName`: R8 renames classes in release builds, which would store "c" and lose
     * the specific message.
     */
    fun of(e: AiError): String = when (e) {
        is AiError.InvalidKey -> INVALID_KEY
        is AiError.RateLimited -> RATE_LIMITED
        is AiError.QuotaExhausted -> QUOTA
        is AiError.ModelNotFound -> "ModelNotFound"
        is AiError.ContentRefused -> "ContentRefused"
        is AiError.BadResponse -> "BadResponse"
        is AiError.InvalidRequest -> "InvalidRequest"
        is AiError.Network -> NETWORK
        is AiError.Timeout -> "Timeout"
        is AiError.Server -> "Server"
        is AiError.NoConsent -> "NoConsent"
    }

    /** Errors where waiting and trying again usually works. */
    fun isTransient(e: AiError?): Boolean = e is AiError.Timeout || e is AiError.Server || e is AiError.RateLimited
}

private const val MESSAGE_CHARS = 300

/** One request, as an import's Details lists it. The provider already took the key out of the message. */
fun AiChain.Attempt.record(): AttemptRecord {
    val err = error
    return AttemptRecord(
        atMs = startedAtMs,
        serviceId = profile.id,
        serviceName = profile.name,
        model = usage?.model ?: profile.model,
        durationMs = durationMs,
        result = err?.let(AiErrorCodes::of) ?: AttemptRecord.OK,
        httpStatus = err?.reply?.httpStatus,
        providerCode = err?.reply?.code,
        quota = (err as? AiError.RateLimited)?.quota ?: (err as? AiError.QuotaExhausted)?.quota,
        message = (err?.reply?.message ?: err?.message)?.take(MESSAGE_CHARS),
        retryAfterMs = (err as? AiError.RateLimited)?.retryAfterMs,
    )
}
