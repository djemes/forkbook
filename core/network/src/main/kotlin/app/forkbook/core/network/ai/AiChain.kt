package app.forkbook.core.network.ai

import app.forkbook.core.model.AiProfile
import app.forkbook.core.model.ProviderId
import java.time.Instant
import kotlin.time.TimeSource

/**
 * The "Use in this order" chain, ported from Forkcast. Pure logic: the caller supplies the providers and persists
 * what [Outcome.attempts] reports (usage, cooldowns, needs-attention).
 *
 * Next service on a limit, a busy or failing service, a missing model; stop on a refusal or an unusable answer
 * (after one more try on the same service), since another service would likely answer the same way; stop at once
 * when offline. A rejected key marks its service and skips it.
 */
object AiChain {

    data class Attempt(
        val profile: AiProfile,
        val error: AiError?,
        /** Skip this profile until then (its limit), or null. */
        val cooldownUntil: Long?,
        /** Key rejected: mark the profile. */
        val needsAttention: Boolean,
        /** The model that answered and the tokens it counted, when it answered. */
        val usage: Usage? = null,
        /** When the request started (epoch ms) and how long it took, for an import's Details. */
        val startedAtMs: Long = 0,
        val durationMs: Long = 0,
    )

    data class Usage(val model: String, val inputTokens: Int?, val outputTokens: Int?)

    sealed interface Outcome<out O> {
        val attempts: List<Attempt>

        data class Success<O>(val profile: AiProfile, val result: AiResult<O>, override val attempts: List<Attempt>) : Outcome<O>

        /**
         * Nothing answered. [retryAtMs] is when trying again makes sense (the earliest limit reset, or null = as soon as
         * conditions change, e.g. the network is back). [finalError] is what the user should read; [retryable] false
         * means a retry with the same input will fail the same way (refusal, unusable answer) and needs the user.
         */
        data class Failure(
            val finalError: AiError?,
            val retryAtMs: Long?,
            val retryable: Boolean,
            override val attempts: List<Attempt>,
        ) : Outcome<Nothing>
    }

    /** Profiles the chain would try now, in order. [ignoreCooldown]: the user tapped Retry now. */
    fun usable(profiles: List<AiProfile>, now: Instant, ignoreCooldown: Boolean = false): List<AiProfile> =
        profiles.filter { it.enabled && !it.needsAttention && (ignoreCooldown || (it.cooldownUntil ?: 0) <= now.toEpochMilli()) }.sortedBy { it.order }

    /**
     * One pass through the chain. [only]: "Try with another service" (that one alone, even if it's paused);
     * [onAttempt] is told before each profile is asked, so a screen can say who; [onResult] after each request.
     */
    @Suppress("LongParameterList") // Forkcast's signature, with the request builder now generic.
    suspend fun <O> run(
        profiles: List<AiProfile>,
        now: Instant,
        providerFor: (AiProfile) -> AiProvider,
        requestFor: (AiProfile) -> AiRequest<O>,
        only: String? = null,
        ignoreCooldown: Boolean = false,
        onAttempt: suspend (AiProfile) -> Unit = {},
        onResult: suspend (Attempt) -> Unit = {},
    ): Outcome<O> {
        val attempts = mutableListOf<Attempt>()
        var reported = 0
        suspend fun report() {
            while (reported < attempts.size) onResult(attempts[reported++])
        }
        val candidates = if (only != null) profiles.filter { it.id == only && !it.needsAttention } else usable(profiles, now, ignoreCooldown)
        if (candidates.isEmpty()) {
            val waiting = profiles.filter { it.enabled && !it.needsAttention }.mapNotNull { it.cooldownUntil }.minOrNull()
            return Outcome.Failure(null, waiting, retryable = waiting != null, attempts)
        }
        var last: AiError? = null
        val startMs = now.toEpochMilli()
        val clock = TimeSource.Monotonic.markNow()
        for (profile in candidates) {
            val provider = providerFor(profile)
            onAttempt(profile)
            val began = clock.elapsedNow().inWholeMilliseconds
            var result = provider.run(requestFor(profile))
            // Unusable output gets one more try on the same profile, then the chain stops.
            val first = result.exceptionOrNull() as? AiError
            if (first is AiError.BadResponse) {
                attempts += Attempt(profile, first, null, false, startedAtMs = startMs + began, durationMs = clock.elapsedNow().inWholeMilliseconds - began)
                result = provider.run(requestFor(profile))
            }
            val error = result.exceptionOrNull()?.let { it as? AiError ?: AiError.BadResponse(null, it.message) }
            val at = startMs + began
            val took = clock.elapsedNow().inWholeMilliseconds - began
            if (error == null) {
                val r = result.getOrThrow()
                attempts += Attempt(profile, null, null, false, Usage(r.model, r.inputTokens, r.outputTokens), at, took)
                report()
                return Outcome.Success(profile, r, attempts)
            }
            last = error
            attempts += attemptFor(profile, error, now, at, took)
            when (error) {
                // Offline: every profile would fail the same way. Wait for the network.
                is AiError.Network -> {
                    report()
                    return Outcome.Failure(error, null, retryable = true, attempts)
                }
                // Another service would likely fail the same way: show the error.
                is AiError.ContentRefused, is AiError.BadResponse -> {
                    report()
                    return Outcome.Failure(error, null, retryable = false, attempts)
                }
                else -> report()
            }
        }
        val retryAt = attempts.mapNotNull { it.cooldownUntil }.minOrNull()
        return Outcome.Failure(last, retryAt, retryable = true, attempts)
    }

    private fun attemptFor(profile: AiProfile, error: AiError, now: Instant, at: Long, took: Long): Attempt = when (error) {
        is AiError.InvalidKey -> Attempt(profile, error, null, needsAttention = true, startedAtMs = at, durationMs = took)
        is AiError.RateLimited, is AiError.QuotaExhausted -> Attempt(profile, error, cooldownFor(profile, error, now), false, startedAtMs = at, durationMs = took)
        else -> Attempt(profile, error, null, false, startedAtMs = at, durationMs = took)
    }

    fun cooldownFor(profile: AiProfile, error: AiError, now: Instant): Long = when (error) {
        is AiError.RateLimited -> now.toEpochMilli() + (error.retryAfterMs ?: QuotaWindows.SHORT_COOLDOWN_MS)
        is AiError.QuotaExhausted -> error.resetsAtMs ?: if (profile.provider == ProviderId.GEMINI) {
            QuotaWindows.nextMidnightPacific(now).toEpochMilli()
        } else {
            now.toEpochMilli() + QuotaWindows.UNKNOWN_RESET_MS
        }
        else -> now.toEpochMilli()
    }
}
