package app.forkbook.core.data

import app.forkbook.core.data.ai.AiRun
import app.forkbook.core.data.ai.AiTasks
import app.forkbook.core.model.AiProfile
import app.forkbook.core.model.ProviderId
import app.forkbook.core.model.TierLabel
import app.forkbook.core.network.ai.AiChain
import app.forkbook.core.network.ai.AiTask

/**
 * AI for the queue's tests: answers what the test says, by task id, and records what each task was asked. Off by
 * default, so a test that doesn't set it sees the app as it is with no AI service.
 */
class FakeAi : AiTasks {
    var isAvailable = false

    /** The answer for a task id; null answers [AiRun.NotSetUp]. */
    val answers = mutableMapOf<String, () -> AiRun<Any>>()

    /** Requests reported to the job's log before the answer, as the real chain reports them. */
    var attempts: List<AiChain.Attempt> = emptyList()

    /** Every task asked, with its input, oldest first. */
    val asked = mutableListOf<Pair<String, Any?>>()

    /** The one-off choices of each run: "Try with another service" and "Retry now". */
    val options = mutableListOf<Pair<String?, Boolean>>()

    override suspend fun available() = isAvailable

    @Suppress("UNCHECKED_CAST") // The test sets an answer of the task's own type.
    override suspend fun <I, O> run(
        task: AiTask<I, O>,
        input: I,
        only: String?,
        ignoreCooldown: Boolean,
        onAttempt: suspend (AiProfile) -> Unit,
        onResult: suspend (AiChain.Attempt) -> Unit,
        onSent: (() -> Unit)?,
    ): AiRun<O> {
        asked += task.id to input
        options += only to ignoreCooldown
        if (!isAvailable) return AiRun.NotSetUp
        val answer = answers[task.id]?.invoke() ?: AiRun.NotSetUp
        // The chain reports each request as it ends, the answer's own included.
        val reported = attempts + ((answer as? AiRun.Failed)?.outcome?.attempts ?: (answer as? AiRun.Answered<*>)?.attempts.orEmpty())
        reported.forEach {
            onAttempt(it.profile)
            onResult(it)
        }
        return answer as AiRun<O>
    }

    companion object {
        val GEMINI = AiProfile("p1", "Gemini 3.5 Flash-Lite", ProviderId.GEMINI, "gemini-3.5-flash-lite", null, TierLabel.FREE, 0, true, false, null)
        val CLAUDE = AiProfile("p2", "Claude Haiku 5.5", ProviderId.CLAUDE, "claude-haiku-5-5", null, TierLabel.PAID, 1, true, false, null)

        fun <O : Any> answer(value: O, profile: AiProfile = GEMINI): AiRun<Any> = AiRun.Answered(value, emptyList(), profile, profile.model, emptyList())
    }
}
