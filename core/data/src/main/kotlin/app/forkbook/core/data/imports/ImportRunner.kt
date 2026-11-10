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
import app.forkbook.core.model.CookbookCandidate
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.ImportPhase
import app.forkbook.core.model.ImportProblem
import app.forkbook.core.model.ImportStatus
import app.forkbook.core.model.RecipeDraft
import app.forkbook.core.model.SourcePlatform
import app.forkbook.core.model.RecipeAim
import app.forkbook.core.network.ai.AdaptInput
import app.forkbook.core.network.ai.AdaptRecipeTask
import app.forkbook.core.network.ai.AdaptedRecipe
import app.forkbook.core.network.ai.AiChain
import app.forkbook.core.network.ai.AiError
import app.forkbook.core.network.ai.AiTask
import app.forkbook.core.network.ai.WriteInput
import app.forkbook.core.network.ai.WriteRecipeTask
import app.forkbook.core.network.ai.WrittenRecipe
import app.forkbook.core.network.ai.FindSourceInput
import app.forkbook.core.network.ai.FindSourceTask
import app.forkbook.core.network.ai.NormalizeIngredientsTask
import app.forkbook.core.network.ai.ParseRecipeInput
import app.forkbook.core.network.ai.ParseRecipeTask
import app.forkbook.core.network.ai.ParsedRecipe
import app.forkbook.core.network.ai.SourceGuess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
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
    private val books: CookbookFiles,
    private val reader: CookbookReader,
    private val clock: Clock,
) {
    private val dao = db.importDao()

    /** When a cookbook's last recipe went to an AI, for [ImportPolicy.BATCH_PACE_MS]. */
    private var lastBatchAsk = 0L

    /**
     * Runs everything due once, and returns the delay until the next try, or null when nothing is waiting. What's
     * waiting for a connection comes back after [OFFLINE_RECHECK_MS]; the work itself won't start until there is one.
     */
    suspend fun runDue(): Long? {
        dao.unfinished().filter { !it.readingBook && it.kind !in OWN_RUNNERS && (it.nextTryAt ?: 0L) <= clock.now() }.forEach { run(it) }
        // A cookbook's pages are read by [readBooks], which needs no connection; pictures by [PictureDownloads]. A video
        // search beta 8 left running has no runner any more: it goes.
        dao.unfinished().filter { it.kind == ImportKind.VIDEOS }.forEach { dao.upsert(it.copy(status = ImportStatus.DISCARDED)) }
        val left = dao.unfinished().filterNot { it.readingBook || it.kind in OWN_RUNNERS }
        if (left.isEmpty()) return null
        val next = left.mapNotNull { it.nextTryAt }.minOrNull() ?: return OFFLINE_RECHECK_MS
        return (next - clock.now()).coerceAtLeast(0L)
    }

    /**
     * Reads the next pages of each cookbook waiting to be read, on the phone, with or without a connection (CLAUDE.md
     * rule 11). True while pages are left. A book with all its pages read gets its checklist, or is read as one recipe.
     */
    /** Whether a cookbook is waiting to be read. */
    suspend fun hasBooks(): Boolean = dao.unfinished().any { it.readingBook }

    suspend fun readBooks(): Boolean {
        dao.unfinished().filter { it.readingBook }.forEach { readBook(it) }
        return dao.unfinished().any { it.readingBook }
    }

    private suspend fun readBook(row: ImportJobEntity) {
        val reading = row.copy(status = ImportStatus.FETCHING, nextTryAt = null, problem = null)
        dao.upsert(reading)
        val read = if (row.kind == ImportKind.IMAGE) readPhotos(row) else readPdf(row)
        if (discarded(row.id)) return
        when (read) {
            is BookRead.Pages -> {
                books.appendPages(row.id, read.texts, first = row.pagesRead == 0)
                val done = reading.copy(pagesRead = row.pagesRead + read.texts.size, pageCount = read.pageCount)
                if (done.pagesRead < read.pageCount && read.texts.isNotEmpty()) dao.upsert(done.copy(status = ImportStatus.QUEUED)) else bookRead(done)
            }
            BookRead.Locked -> bookFailed(reading, ImportProblem.PDF_LOCKED)
            BookRead.Unreadable -> bookFailed(reading, unreadable(row))
            BookRead.TooLarge -> bookFailed(reading, ImportProblem.PDF_TOO_LARGE)
        }
    }

    private suspend fun readPdf(row: ImportJobEntity): BookRead {
        val file = books.pdf(row.id)
        return if (file.exists()) reader.read(file, row.pagesRead, Cookbooks.PAGES_PER_RUN) else BookRead.Unreadable
    }

    /** Page photos, a few at a time like a PDF's pages, each read by text recognition. */
    private suspend fun readPhotos(row: ImportJobEntity): BookRead {
        val photos = books.photos(row.id)
        if (photos.isEmpty()) return BookRead.Unreadable
        return BookRead.Pages(photos.size, photos.drop(row.pagesRead).take(Cookbooks.PAGES_PER_RUN).map { reader.readPhoto(it) })
    }

    private fun unreadable(row: ImportJobEntity) = if (row.kind == ImportKind.IMAGE) ImportProblem.PHOTOS_UNREADABLE else ImportProblem.PDF_UNREADABLE

    /**
     * Every page read: the PDF goes (its text is what's needed), and the recipes are found by rules. Two or more make
     * the checklist; one, or none in a short text, is read as one recipe, by the rules or an AI as any paste is. Page
     * photos stay, for the review, until the recipes from them are saved or discarded.
     */
    private suspend fun bookRead(row: ImportJobEntity) {
        val pages = books.pages(row.id)
        books.deletePdf(row.id)
        val found = Cookbooks.split(pages)
        val all = pages.joinToString("\n") { it.text }.trim()
        when {
            found.size >= Cookbooks.CHECKLIST_FROM -> {
                books.saveRecipes(row.id, found.map { it.text })
                val candidates = found.map { CookbookCandidate(it.title, it.firstPage, it.lastPage, it.sure) }
                val ready = row.copy(status = ImportStatus.CANDIDATES_READY, candidatesJson = encodeCandidates(candidates))
                dao.upsert(ready)
                notifications.candidates(ready.toModel())
            }
            all.count(Char::isLetter) < MIN_BOOK_LETTERS -> bookFailed(row, unreadable(row))
            else -> {
                val one = found.singleOrNull()
                val text = one?.text ?: all
                val platform = if (row.kind == ImportKind.IMAGE) SourcePlatform.PHOTO else SourcePlatform.PDF
                when (val outcome = Cookbooks.read(text, Cookbooks.base(row.bookTitle, one, platform, text))) {
                    // The AI reads it on the next run that has a connection.
                    is ImportOutcome.NeedsAi -> dao.upsert(
                        row.copy(status = ImportStatus.QUEUED, aiStep = outcome.step, aiInput = outcome.text, draftJson = encode(outcome.base), tries = 0),
                    )
                    else -> apply(row, outcome)
                }
            }
        }
    }

    private suspend fun bookFailed(row: ImportJobEntity, problem: ImportProblem) {
        books.deletePdf(row.id)
        needsHand(row.copy(status = ImportStatus.FAILED, problem = problem))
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
        // A cookbook's recipes go one at a time, paced to the free tiers' per-minute limits.
        if (row.parentJobId != null) {
            val wait = lastBatchAsk + ImportPolicy.BATCH_PACE_MS - clock.now()
            if (wait > 0) delay(wait)
            lastBatchAsk = clock.now()
            if (discarded(row.id)) return@coroutineScope
        }
        val tries = row.tries + 1
        patch(row.id) { it.copy(tries = tries, phase = ImportPhase.SENDING, phaseSince = clock.now(), activeService = null) }
        val aim = base.aim ?: RecipeAim()
        val run: AiRun<Any> = when (step) {
            AiStep.FIND_SOURCE -> runTask(row, FindSourceTask, FindSourceInput(row.aiInput.orEmpty(), base.title, base.author))
            AiStep.WRITE -> runTask(row, WriteRecipeTask, WriteInput(row.aiInput.orEmpty(), aim.targets, aim.maxMinutes, base.language))
            AiStep.FIT -> runTask(row, AdaptRecipeTask, AdaptInput(base, aim.targets, aim.maxMinutes, decodeMisses(row.correction), base.language, base.adaptGoal))
            AiStep.ADAPT -> runTask(row, AdaptRecipeTask, AdaptInput(base, aim.targets, aim.maxMinutes, language = base.language, goal = base.adaptGoal))
            else -> runTask(row, ParseRecipeTask, parseInput(step, row, base))
        }
        if (discarded(row.id)) return@coroutineScope
        val current = (dao.job(row.id) ?: return@coroutineScope).cleared()
        // A search for the full recipe is an extra: without an answer, the post's own words make the search. A recipe
        // to write or adapt has nothing to fall back on: it says no AI service could take it.
        val withoutAi: suspend () -> Unit = {
            if (step == AiStep.WRITE || step == AiStep.ADAPT) {
                fail(current.copy(aiError = AiErrorCodes.NO_SERVICE))
            } else {
                apply(current.copy(aiStep = null, correction = null), ImportPipeline.fallback(step, base))
            }
        }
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
                is WrittenRecipe -> ready(current, ImportPipeline.written(base, value.draft, service = run.profile?.name ?: run.model))
                is AdaptedRecipe -> ready(current, ImportPipeline.fitted(base, value.draft, value.changes, service = run.profile?.name ?: run.model))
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
        if (keyProblem) notifications.keyProblem() else handNeeded(failed)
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
        if (row.parentJobId == null) notifications.ready(row.toModel(), draft.title) else batchCheck(row.parentJobId)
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
        handNeeded(row)
    }

    private suspend fun handNeeded(row: ImportJobEntity) {
        if (row.parentJobId == null) notifications.needsHand(row.toModel()) else batchCheck(row.parentJobId)
    }

    /** A cookbook's recipes say so once, when the last of them is read, not one notification each. */
    private suspend fun batchCheck(parentId: String) {
        val children = dao.children(parentId)
        if (children.any { it.status in RUNNING }) return
        val parent = dao.job(parentId) ?: return
        notifications.bookDone(
            parent.toModel(),
            ready = children.count { it.status == ImportStatus.READY_FOR_REVIEW },
            needHand = children.count { it.status == ImportStatus.NEEDS_INPUT || it.status == ImportStatus.FAILED },
        )
    }

    /** Discard can land during a fetch. What the fetch brought back must not undo it. */
    private suspend fun discarded(id: String) = dao.job(id)?.status != ImportStatus.FETCHING

    private suspend fun tryAgain(row: ImportJobEntity) {
        val now = clock.now()
        when {
            !online.isOnline() -> dao.upsert(row.copy(status = ImportStatus.WAITING_NETWORK))
            !ImportPolicy.canRetryTransient(row.tries + 1, row.runStartedAt ?: row.createdAt, now) -> {
                val failed = row.copy(status = ImportStatus.FAILED, problem = ImportProblem.UNREACHABLE, tries = row.tries + 1)
                dao.upsert(failed)
                handNeeded(failed)
            }
            else -> dao.upsert(row.copy(status = ImportStatus.QUEUED, tries = row.tries + 1, nextTryAt = now + ImportPolicy.backoffMs(row.tries + 1)))
        }
    }

    /** Waited past the 25-hour cap: stopped, and Retry starts it again (Forkcast's "ran too long and was stopped"). */
    private suspend fun stop(row: ImportJobEntity) {
        val stopped = row.cleared().copy(status = ImportStatus.FAILED, problem = ImportProblem.STOPPED, nextTryAt = null)
        dao.upsert(stopped)
        handNeeded(stopped)
    }

    /** Reads the current row, changes it and writes it back, while the job is still running (a discard wins). */
    private suspend fun patch(id: String, change: (ImportJobEntity) -> ImportJobEntity) {
        dao.job(id)?.takeIf { it.status == ImportStatus.FETCHING }?.let { dao.upsert(change(it)) }
    }

    private companion object {
        const val OFFLINE_RECHECK_MS = 30_000L

        /** Fewer letters than this in a whole PDF: nothing readable, not even by text recognition. */
        const val MIN_BOOK_LETTERS = 20
        val RUNNING = setOf(ImportStatus.QUEUED, ImportStatus.FETCHING, ImportStatus.WAITING_NETWORK, ImportStatus.WAITING_AI_QUOTA)

        /** Entries with a runner of their own. */
        private val OWN_RUNNERS = setOf(ImportKind.PICTURES, ImportKind.VIDEOS)
    }
}

/** A PDF or page photos still being read, by [ImportRunner.readBooks]. */
internal val ImportJobEntity.readingBook: Boolean
    get() = kind.isBook && candidatesJson == null && draftJson == null && aiStep == null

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
