package app.forkbook.core.data.ai

import app.forkbook.core.data.Clock
import app.forkbook.core.data.db.AiDao
import app.forkbook.core.data.db.AiResultCacheEntity
import app.forkbook.core.data.settings.ConsentRepository
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.model.AiProfile
import app.forkbook.core.model.AiRecipient
import app.forkbook.core.network.ai.AiChain
import app.forkbook.core.network.ai.AiError
import app.forkbook.core.network.ai.AiTask
import app.forkbook.core.network.ai.request
import kotlinx.coroutines.flow.first
import java.security.MessageDigest
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/** How running a task went (planning/ARCHITECTURE.md §6). */
sealed interface AiRun<out O> {
    /** [profile] is null when the answer came from the cache: nothing was sent, nothing was counted. */
    data class Answered<O>(
        val value: O,
        val warnings: List<String>,
        val profile: AiProfile?,
        val model: String,
        val attempts: List<AiChain.Attempt>,
    ) : AiRun<O> {
        val fromCache: Boolean get() = profile == null
    }

    /** AI help is switched off in Settings › AI services. Nothing was sent. */
    data object Off : AiRun<Nothing>

    /** No AI service is set up. Nothing was sent. */
    data object NotSetUp : AiRun<Nothing>

    /** Services are set up but none of their recipients may receive recipes yet. Nothing was sent. */
    data class NeedsConsent(val profile: AiProfile) : AiRun<Nothing>

    /** No service answered: the chain's reasons and when to try again. */
    data class Failed(val outcome: AiChain.Outcome.Failure) : AiRun<Nothing>
}

/**
 * Runs one task through the user's services in order, as Forkcast's estimate repository runs a meal: only on a user's
 * action or a job they started (CLAUDE.md rule 3), only to recipients they allowed (rule 4), and an answer is kept so
 * the same request never costs twice. What the chain learns (limits, rejected keys, tokens) is recorded.
 */
@Singleton
class AiRunner @Inject constructor(
    private val ai: AiRepository,
    private val dao: AiDao,
    private val settings: SettingsRepository,
    private val consent: ConsentRepository,
    private val clock: Clock,
) : AiTasks {
    override suspend fun <I, O> run(
        task: AiTask<I, O>,
        input: I,
        only: String?,
        ignoreCooldown: Boolean,
        onAttempt: suspend (AiProfile) -> Unit,
        onResult: suspend (AiChain.Attempt) -> Unit,
        onSent: (() -> Unit)?,
    ): AiRun<O> {
        if (!settings.settings.first().ai.enabled) return AiRun.Off
        val profiles = ai.profilesNow()
        if (profiles.none { it.enabled }) return AiRun.NotSetUp
        val allowed = profiles.filter { consent.hasAiConsent(AiRecipient.of(it)) }
        if (allowed.none { it.enabled }) return AiRun.NeedsConsent(profiles.first { it.enabled })

        val key = cacheKey(task, task.userText(input))
        cached(task, key)?.let { return it }

        val outcome = AiChain.run(
            profiles = allowed,
            now = Instant.ofEpochMilli(clock.now()),
            providerFor = ai::providerFor,
            requestFor = { p -> task.request(input, p.model, onSent) },
            only = only,
            ignoreCooldown = ignoreCooldown,
            onAttempt = onAttempt,
            onResult = onResult,
        )
        ai.recordAttempts(outcome.attempts)
        return when (outcome) {
            is AiChain.Outcome.Success -> {
                val now = clock.now()
                dao.dropCachedBefore(now - KEEP_MS)
                dao.putCached(AiResultCacheEntity(key, task.id, task.version, outcome.result.rawJson, outcome.result.model, now))
                AiRun.Answered(outcome.result.value, outcome.result.warnings, outcome.profile, outcome.result.model, outcome.attempts)
            }
            is AiChain.Outcome.Failure -> AiRun.Failed(outcome)
        }
    }

    /**
     * Whether a task could run: AI help is on and a service is set up. A service still waiting for permission counts,
     * since the run then asks for it.
     */
    override suspend fun available(): Boolean = settings.settings.first().ai.enabled && ai.profilesNow().any { it.enabled }

    private suspend fun <O> cached(task: AiTask<*, O>, key: String): AiRun<O>? {
        val hit = dao.cached(key) ?: return null
        if (hit.createdAt < clock.now() - KEEP_MS) return null
        // A kept answer this version can't read any more is simply asked again.
        val parsed = try {
            task.parse(hit.json)
        } catch (_: AiError) {
            return null
        }
        return AiRun.Answered(parsed.value, parsed.warnings, profile = null, model = hit.model, attempts = emptyList())
    }

    companion object {
        /** Answers are kept 180 days: long enough for re-importing, short enough not to grow forever. */
        private const val KEEP_MS = 180L * 24 * 60 * 60 * 1000

        /** The task, its prompt version and the exact text sent: a new prompt or new words never reuse an old answer. */
        fun cacheKey(task: AiTask<*, *>, userText: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest("${task.id}\n${task.version}\n${task.system}\n$userText".encodeToByteArray())
            return task.id + ":" + digest.joinToString("") { "%02x".format(it) }
        }
    }
}
