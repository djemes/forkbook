package app.forkbook.core.data.imports

import app.forkbook.core.data.Clock
import app.forkbook.core.data.ai.AiErrorCodes
import app.forkbook.core.data.ai.AiRun
import app.forkbook.core.data.ai.AiTasks
import app.forkbook.core.data.ai.record
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.db.ImportJobEntity
import app.forkbook.core.importer.ImportPolicy
import app.forkbook.core.model.AiStep
import app.forkbook.core.model.ImportPhase
import app.forkbook.core.model.ImportProblem
import app.forkbook.core.model.ImportStatus
import app.forkbook.core.model.RecipeDraft
import app.forkbook.core.network.ai.AiChain
import app.forkbook.core.network.ai.AiError
import app.forkbook.core.network.ai.AiTask
import app.forkbook.core.network.ai.FindSourceInput
import app.forkbook.core.network.ai.FindSourceTask
import app.forkbook.core.network.ai.NormalizeIngredientsTask
import app.forkbook.core.network.ai.ParseRecipeInput
import app.forkbook.core.network.ai.ParseRecipeTask
import app.forkbook.core.network.ai.ParsedRecipe
import app.forkbook.core.network.ai.SourceGuess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Whether an ingredient line needs an AI's hint to be matched (NUT-3): [app.forkbook.core.data.nutrition.NutritionRepository]. */
fun interface LineCheck {
    suspend fun needsHint(text: String): Boolean
}

/**
 * The background side of the queue, from the worker: takes what's due, one at a time, and says when to run next. Each
 * outcome schedules its own next try, so the screen can say when (Forkcast's `EstimatePolicy`).
 *
 * Rules first, then AI when the rules find nothing and the user has AI set up (CLAUDE.md rule 3): the share started
 * the job, so its AI requests are ones the user asked for. Every request goes into the job's attempt log as it ends.
 */
@Singleton
@Suppress("TooManyFunctions") // One import's whole run, a function per step, as Forkcast's estimate repository.
class ImportRunner @Inject constructor(
    db: ForkbookDatabase,
    private val pipeline: ImportPipeline,
    private val pictures: DraftPictures,
    private val online: OnlineCheck,
    private val notifications: ImportNotifications,
    private val ai: AiTasks,
    private val lines: LineCheck,
    private val clock: Clock,
) {
    private val dao = db.importDao()

    /**
     * Runs everything due once, and returns the delay until the next try, or null when nothing is waiting. What's
     * waiting for a connection comes back after [OFFLINE_RECHECK_MS]; the work itself won't start until there is one.
     */
    suspend fun runDue(): Long? {
        dao.unfinished().filter { (it.nextTryAt ?: 0L) <= clock.now() }.forEach { run(it) }
        val left = dao.unfinished()
        if (left.isEmpty()) return null
        val next = left.mapNotNull { it.nextTryAt }.minOrNull() ?: return OFFLINE_RECHECK_MS
        return (next - clock.now()).coerceAtLeast(0L)
    }

    private suspend fun run(row: ImportJobEntity) {
        if (ImportPolicy.pastHardCap(row.runStartedAt ?: row.createdAt, clock.now())) {
            stop(row)
            return
        }
        val fetching = row.copy(status = ImportStatus.FETCHING, nextTryAt = null)
        dao.upsert(fetching)
        if (row.aiStep != null) {
            ask(fetching)
            return
        }
        val outcome = pipeline.run(fetching.toModel())
        if (discarded(row.id)) return
        apply(fetching, outcome)
    }

    private suspend fun apply(row: ImportJobEntity, outcome: ImportOutcome) {
        when (outcome) {
            is ImportOutcome.Ready -> ready(row, outcome.draft)
            is ImportOutcome.NeedsInput -> needsHand(row.copy(status = ImportStatus.NEEDS_INPUT, problem = outcome.problem, draftJson = outcome.draft?.let(::encode)))
            is ImportOutcome.Failed -> needsHand(row.copy(status = ImportStatus.FAILED, problem = outcome.problem))
            ImportOutcome.TryAgain -> tryAgain(row)
            is ImportOutcome.NeedsAi -> {
                // From here a retry asks the AI again with these words, with no new fetch. Its tries start over.
                val asking = row.copy(aiStep = outcome.step, aiInput = outcome.text, draftJson = encode(outcome.base), tries = 0)
                dao.upsert(asking)
                ask(asking)
            }
        }
    }

    // ---- The AI step

    /** One pass through the user's services for the job's [ImportJobEntity.aiStep]. */
    @Suppress("CyclomaticComplexMethod") // One branch per way a run can end, nothing else.
    private suspend fun ask(row: ImportJobEntity): Unit = coroutineScope {
        val step = row.aiStep ?: return@coroutineScope
        val base = row.toModel().draft ?: RecipeDraft()
        val tries = row.tries + 1
        patch(row.id) { it.copy(tries = tries, phase = ImportPhase.SENDING, phaseSince = clock.now(), activeService = null) }
        val run: AiRun<Any> = if (step == AiStep.FIND_SOURCE) {
            runTask(row, FindSourceTask, FindSourceInput(row.aiInput.orEmpty(), base.title, base.author))
        } else {
            runTask(row, ParseRecipeTask, parseInput(step, row, base))
        }
        if (discarded(row.id)) return@coroutineScope
        val current = (dao.job(row.id) ?: return@coroutineScope).cleared()
        // A search for the full recipe is an extra: without an answer, the post's own words make the search.
        val withoutAi: suspend () -> Unit = { apply(current.copy(aiStep = null), ImportPipeline.fallback(step, base)) }
        when (run) {
            AiRun.Off, AiRun.NotSetUp -> withoutAi()
            is AiRun.NeedsConsent ->
                if (step == AiStep.FIND_SOURCE) {
                    withoutAi()
                } else {
                    // Reading the recipe waits for the user's Allow.
                    needsHand(current.copy(status = ImportStatus.NEEDS_INPUT, problem = ImportProblem.AI_NEEDS_PERMISSION, aiErrorService = run.profile.name))
                }
            is AiRun.Failed -> if (step == AiStep.FIND_SOURCE) withoutAi() else failed(current, run.outcome, tries)
            is AiRun.Answered -> when (val value = run.value) {
                is SourceGuess -> {
                    val found = base.copy(searchQuery = value.query, title = base.title ?: value.dish)
                    apply(current.copy(aiStep = null), ImportOutcome.NeedsInput(ImportProblem.POST_HAS_NO_RECIPE, found))
                }
                is ParsedRecipe -> parsed(current, step, base, value, service = run.profile?.name ?: run.model)
                else -> withoutAi()
            }
        }
    }

    private fun parseInput(step: AiStep, row: ImportJobEntity, base: RecipeDraft) = ParseRecipeInput(
        text = row.aiInput.orEmpty(),
        fill = step == AiStep.FILL,
        knownTitle = base.title.takeIf { step == AiStep.PARSE_PAGE || step == AiStep.PARSE_CAPTION },
        previous = base.takeIf { step == AiStep.CORRECT },
        correction = row.correction?.takeIf { step == AiStep.CORRECT },
    )

    private suspend fun parsed(row: ImportJobEntity, step: AiStep, base: RecipeDraft, parsed: ParsedRecipe, service: String) {
        when {
            parsed.isRecipe -> ready(row, ImportPipeline.withAi(base, parsed, service))
            // A caption that read like a recipe but wasn't: look for the full recipe instead, in the same run.
            step == AiStep.PARSE_CAPTION -> {
                val searching = row.copy(aiStep = AiStep.FIND_SOURCE, status = ImportStatus.FETCHING, tries = 0)
                dao.upsert(searching)
                ask(searching)
            }
            else -> apply(row.copy(aiStep = null), ImportPipeline.fallback(step, base))
        }
    }

    /** Forkcast's `runChain` failure branch: wait for a connection or a reset, try again soon, or stop and say why. */
    @Suppress("CyclomaticComplexMethod") // Forkcast's branch, case for case.
    private suspend fun failed(row: ImportJobEntity, outcome: AiChain.Outcome.Failure, tries: Int) {
        val err = outcome.finalError
        val retryAt = outcome.retryAtMs
        val now = clock.now()
        val runStart = row.runStartedAt ?: row.createdAt
        // Name the service that gave this error, so the card says "Gemini rejected the key".
        val last = outcome.attempts.lastOrNull { it.error === err }?.profile
        val failed = row.copy(
            aiError = err?.let(AiErrorCodes::of),
            aiErrorDetail = err?.message,
            aiErrorService = last?.name ?: row.aiErrorService,
            phase = null,
            phaseSince = null,
            activeService = null,
            onlyServiceId = null,
            ignoreCooldown = false,
        )
        when {
            // Nothing could be tried: every service is off or has a rejected key.
            outcome.attempts.isEmpty() && retryAt == null -> fail(failed.copy(aiError = AiErrorCodes.NO_SERVICE), keyProblem = true)
            err is AiError.Network ->
                if (ImportPolicy.pastHardCap(runStart, now)) fail(failed) else dao.upsert(failed.copy(status = ImportStatus.WAITING_NETWORK))
            // Every service is at its limit: a long wait is a daily limit, a short one a busy minute.
            outcome.retryable && retryAt != null && retryAt - now > ImportPolicy.SHORT_WAIT_MS ->
                if (ImportPolicy.pastHardCap(runStart, retryAt)) {
                    fail(failed.copy(aiError = failed.aiError ?: AiErrorCodes.QUOTA))
                } else {
                    dao.upsert(failed.copy(status = ImportStatus.WAITING_AI_QUOTA, nextTryAt = retryAt, aiError = failed.aiError ?: AiErrorCodes.QUOTA))
                }
            // Slow or busy: try again with backoff.
            outcome.retryable && (AiErrorCodes.isTransient(err) || retryAt != null) ->
                if (ImportPolicy.canRetryTransient(tries, runStart, now)) {
                    val at = maxOf(retryAt ?: 0L, now + ImportPolicy.backoffMs(tries))
                    dao.upsert(failed.copy(status = ImportStatus.QUEUED, nextTryAt = at, aiError = failed.aiError ?: AiErrorCodes.RATE_LIMITED))
                } else {
                    fail(failed.copy(aiError = failed.aiError ?: AiErrorCodes.RATE_LIMITED))
                }
            // Declined, an unreadable answer, or a setup problem (key, model): the user has to act.
            else -> fail(failed, keyProblem = err is AiError.InvalidKey)
        }
    }

    private suspend fun fail(row: ImportJobEntity, keyProblem: Boolean = false) {
        val failed = row.copy(status = ImportStatus.FAILED, problem = ImportProblem.AI_FAILED, nextTryAt = null)
        dao.upsert(failed)
        if (keyProblem) notifications.keyProblem() else notifications.needsHand(failed.toModel())
    }

    /** Runs [task], keeping the card's step and the attempt log up to date as it goes. */
    private suspend fun <I, O> CoroutineScope.runTask(row: ImportJobEntity, task: AiTask<I, O>, input: I): AiRun<O> = ai.run(
        task = task,
        input = input,
        only = row.onlyServiceId,
        ignoreCooldown = row.ignoreCooldown,
        onAttempt = { p -> patch(row.id) { it.copy(phase = ImportPhase.SENDING, activeService = p.name, phaseSince = clock.now()) } },
        onResult = { a -> patch(row.id) { it.withAttempt(a) } },
        onSent = { launch { patch(row.id) { it.copy(phase = ImportPhase.WAITING, phaseSince = clock.now()) } } },
    )

    // ---- Ready

    /**
     * The draft is ready. First, lines the food database can't place get one batched AI hint (NUT-3), best effort: an
     * answer that doesn't come never holds the import up. Then its picture is kept, and the post that led here goes.
     */
    private suspend fun ready(row: ImportJobEntity, found: RecipeDraft) {
        val hinted = hinted(row, found)
        if (discarded(row.id)) return
        val linked = row.linkedJobId?.let { dao.job(it) }
        val draft = hinted.copy(
            coverPath = hinted.coverPath ?: hinted.imageUrl?.let { pictures.save(it) },
            foundFrom = hinted.foundFrom ?: linked?.input,
        )
        if (discarded(row.id)) {
            if (draft.coverPath != found.coverPath) draft.coverPath?.let { pictures.delete(it) }
            return
        }
        val current = dao.job(row.id) ?: row
        dao.upsert(current.cleared().copy(status = ImportStatus.READY_FOR_REVIEW, draftJson = encode(draft), problem = null, aiStep = null, correction = null))
        // The post led here: it has done its job, and this entry carries its link.
        linked?.takeIf { it.status != ImportStatus.DISCARDED }?.let { dao.upsert(it.copy(status = ImportStatus.DISCARDED)) }
        notifications.ready(row.toModel(), draft.title)
    }

    private suspend fun hinted(row: ImportJobEntity, draft: RecipeDraft): RecipeDraft {
        if (draft.ingredients.none { it.aiName == null } || !ai.available()) return draft
        val asked = draft.ingredients.withIndex().filter { (_, line) -> line.aiName == null && lines.needsHint(line.text) }
        if (asked.isEmpty()) return draft
        patch(row.id) { it.copy(phase = ImportPhase.MATCHING, phaseSince = clock.now(), activeService = null) }
        val run = coroutineScope { runTask(row, NormalizeIngredientsTask, asked.map { it.value.text }) }
        val hints = (run as? AiRun.Answered)?.value ?: return draft
        val byLine = hints.associateBy { asked.getOrNull(it.index)?.index }
        return draft.copy(
            ingredients = draft.ingredients.mapIndexed { i, line ->
                byLine[i]?.let { line.copy(aiName = it.name, aiQuery = it.query, aiGrams = it.grams) } ?: line
            },
        )
    }

    // ---- Waiting and stopping

    private suspend fun needsHand(row: ImportJobEntity) {
        dao.upsert(row.copy(nextTryAt = null))
        notifications.needsHand(row.toModel())
    }

    /** Discard can land during a fetch. What the fetch brought back must not undo it. */
    private suspend fun discarded(id: String) = dao.job(id)?.status != ImportStatus.FETCHING

    private suspend fun tryAgain(row: ImportJobEntity) {
        val now = clock.now()
        when {
            !online.isOnline() -> dao.upsert(row.copy(status = ImportStatus.WAITING_NETWORK))
            !ImportPolicy.canRetryTransient(row.tries + 1, row.runStartedAt ?: row.createdAt, now) -> {
                dao.upsert(row.copy(status = ImportStatus.FAILED, problem = ImportProblem.UNREACHABLE, tries = row.tries + 1))
                notifications.needsHand(row.toModel())
            }
            else -> dao.upsert(row.copy(status = ImportStatus.QUEUED, tries = row.tries + 1, nextTryAt = now + ImportPolicy.backoffMs(row.tries + 1)))
        }
    }

    /** Waited past the 25-hour cap: stopped, and Retry starts it again (Forkcast's "ran too long and was stopped"). */
    private suspend fun stop(row: ImportJobEntity) {
        val stopped = row.cleared().copy(status = ImportStatus.FAILED, problem = ImportProblem.STOPPED, nextTryAt = null)
        dao.upsert(stopped)
        notifications.needsHand(stopped.toModel())
    }

    /** Reads the current row, changes it and writes it back, while the job is still running (a discard wins). */
    private suspend fun patch(id: String, change: (ImportJobEntity) -> ImportJobEntity) {
        dao.job(id)?.takeIf { it.status == ImportStatus.FETCHING }?.let { dao.upsert(change(it)) }
    }

    private companion object {
        const val OFFLINE_RECHECK_MS = 30_000L
    }
}

/** The run's passing state gone: no step on screen, no service being asked, no one-off choices left. */
internal fun ImportJobEntity.cleared() = copy(
    phase = null,
    phaseSince = null,
    activeService = null,
    onlyServiceId = null,
    ignoreCooldown = false,
    aiError = null,
    aiErrorDetail = null,
    aiErrorService = null,
)

internal fun ImportJobEntity.withAttempt(a: AiChain.Attempt) =
    copy(attemptsJson = encodeAttempts((decodeAttempts(attemptsJson) + a.record()).takeLast(ImportPolicy.MAX_ATTEMPT_RECORDS)))
