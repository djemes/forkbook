package app.forkbook.core.data.imports

import app.forkbook.core.data.Clock
import app.forkbook.core.data.ai.AiTasks
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.db.ImportDao
import app.forkbook.core.data.db.ImportJobEntity
import app.forkbook.core.data.image.CoverImageStore
import app.forkbook.core.importer.Duplicates
import app.forkbook.core.importer.FoundRecipe
import app.forkbook.core.importer.JsonImage
import app.forkbook.core.importer.RecipeJson
import app.forkbook.core.importer.TextLinks
import app.forkbook.core.model.AdaptGoal
import app.forkbook.core.model.AiStep
import app.forkbook.core.model.AttemptRecord
import app.forkbook.core.model.CookbookCandidate
import app.forkbook.core.model.CookbookLimits
import app.forkbook.core.model.ImportJob
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.ImportProblem
import app.forkbook.core.model.ImportStatus
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.Origin
import app.forkbook.core.model.PdfPictureRef
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.RecipeAim
import app.forkbook.core.model.RecipeDraft
import app.forkbook.core.model.SourcePlatform
import app.forkbook.core.network.ai.AdaptRecipeTask
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.io.InputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Starts the background work. Apart from the repository so tests need no WorkManager. */
fun interface ImportScheduler {
    suspend fun schedule(delayMs: Long)
}

/** Whether the phone has a connection right now. */
fun interface OnlineCheck {
    fun isOnline(): Boolean
}

/**
 * The Imports queue (IMP-1): every link and text is saved here first, so nothing is lost if the app closes or the
 * phone is offline. [ImportRunner] does the work; this is what the screens and the share target use.
 */
@Singleton
@Suppress("TooManyFunctions") // One function per thing the Imports card and the review can do, as Forkcast's estimate repository.
class ImportRepository @Inject constructor(
    db: ForkbookDatabase,
    private val scheduler: ImportScheduler,
    private val online: OnlineCheck,
    private val notifications: ImportNotifications,
    private val ai: AiTasks,
    private val books: CookbookFiles,
    private val clock: Clock,
) {
    private val dao = db.importDao()

    /** What's in the queue, newest first. */
    val jobs: Flow<List<ImportJob>> = dao.observeActive().map { rows -> rows.map { it.toModel() } }

    /** One entry as it changes, for the review while "Correct it" runs. */
    fun observe(id: String): Flow<ImportJob?> = dao.observe(id).map { it?.toModel() }

    suspend fun job(id: String): ImportJob? = dao.job(id)?.toModel()

    /**
     * The page photos an import was read from, for its review: all of a book's photos, or for a recipe picked from one,
     * the photos it was found on. None for anything else.
     */
    /** The PDF [draft]'s picture is chosen from (Phase 8.11), while it's still on the phone. */
    fun pdfPicture(draft: RecipeDraft): PdfPictureRef? = draft.pdfPicture?.takeIf { books.pictureSource(it.source) != null }

    suspend fun photos(id: String): List<File> {
        val job = dao.job(id) ?: return emptyList()
        if (job.kind == ImportKind.IMAGE) return books.photos(id)
        val book = job.parentJobId?.let { dao.job(it) }?.takeIf { it.kind == ImportKind.IMAGE } ?: return emptyList()
        val all = books.photos(book.id)
        val found = book.toModel().candidates.firstOrNull { it.childId == id } ?: return all
        val first = found.firstPage ?: return all
        // Pages count from 1, photos from 0.
        return all.subList((first - 1).coerceIn(0, all.size), (found.lastPage ?: first).coerceIn(first, all.size)).ifEmpty { all }
    }

    /**
     * The caption or recipe text a user pasted for a post or a page that needed it (IMP-5). What the rules can read goes
     * to review now; otherwise an AI reads it, when one is set up, and without one the words go to review as they are.
     */
    suspend fun provideText(id: String, text: String) {
        val job = dao.job(id) ?: return
        val known = job.toModel().draft ?: RecipeDraft(sourceUrl = job.input.takeIf { job.kind == ImportKind.URL })
        val draft = ImportPipeline.withText(text, known)
        if (ImportPipeline.rulesRead(text) || !ai.available()) {
            dao.upsert(job.cleared().copy(status = ImportStatus.READY_FOR_REVIEW, draftJson = encode(draft), problem = null, aiStep = null))
        } else {
            ask(job.copy(draftJson = encode(draft)), AiStep.PARSE_TEXT, text)
        }
    }

    /**
     * "Use what's there" (IMP-7): with AI, a recipe built from the post's words, with what it adds marked; without, the
     * words go to review as they are.
     */
    suspend fun useWhatsThere(id: String) {
        val job = dao.job(id) ?: return
        val words = job.toModel().draft?.notes
        if (words.isNullOrBlank() || !ai.available()) {
            dao.upsert(job.cleared().copy(status = ImportStatus.READY_FOR_REVIEW, problem = null, aiStep = null))
        } else {
            ask(job, AiStep.FILL, words)
        }
    }

    /** "Correct it" (Forkcast's follow-up): the draft as it is on the form, read again with the user's words. */
    suspend fun correct(id: String, draft: RecipeDraft, correction: String) {
        val job = dao.job(id) ?: return
        if (correction.isBlank()) return
        ask(job.copy(draftJson = encode(draft), correction = correction.trim()), AiStep.CORRECT, job.aiInput.orEmpty())
    }

    /**
     * "Make it fit" (DSC-4): the draft as it is on the form goes to an AI with the targets it [misses], and comes back
     * changed to meet them. Like "Correct it", the review follows it until it's ready again.
     */
    suspend fun fit(id: String, draft: RecipeDraft, misses: Set<NutrientKey>) {
        val job = dao.job(id) ?: return
        ask(job.copy(draftJson = encode(draft), correction = encodeMisses(misses)), AiStep.FIT, job.aiInput.orEmpty())
    }

    /** "Find the full recipe" opened: the next link shared in the next half hour belongs to this post (IMP-7). */
    suspend fun findingFullRecipe(id: String) {
        val job = dao.job(id) ?: return
        dao.upsert(job.copy(findingSince = clock.now()))
    }

    /** "Retry now": a fresh run, the services' pauses ignored once. An AI step is asked again with the same words. */
    suspend fun retry(id: String) = restart(id) { it.copy(ignoreCooldown = true, onlyServiceId = null) }

    /** "Try with another service": a fresh run on that one alone, even if it's paused. */
    suspend fun retryWith(id: String, serviceId: String) = restart(id) { it.copy(onlyServiceId = serviceId, ignoreCooldown = true) }

    /** "Edit and retry": the words sent change, as Forkcast's "Edit description and retry". */
    suspend fun editAndRetry(id: String, text: String) {
        if (text.isBlank()) return
        restart(id) { row ->
            val draft = row.toModel().draft
            row.copy(aiInput = text.trim(), ignoreCooldown = true, onlyServiceId = null, draftJson = draft?.copy(userText = text.trim())?.let(::encode) ?: row.draftJson)
        }
    }

    /**
     * "Review without AI", Forkcast's "Log manually instead": what the import found goes to review now, and the AI step
     * goes. Only for words that can go to review as they are (a caption, a paste, a correction).
     */
    suspend fun reviewWithoutAi(id: String) {
        val job = dao.job(id) ?: return
        dao.upsert(job.cleared().copy(status = ImportStatus.READY_FOR_REVIEW, problem = null, aiStep = null, correction = null, nextTryAt = null))
        notifications.clear(id)
    }

    /** Edits kept for later ("Save as draft", IMP-9): the entry stays in Imports. */
    suspend fun saveDraft(id: String, draft: RecipeDraft) {
        val job = dao.job(id) ?: return
        dao.upsert(job.copy(draftJson = encode(draft), status = ImportStatus.READY_FOR_REVIEW))
    }

    suspend fun markSaved(id: String, recipeId: String) {
        val job = dao.job(id) ?: return
        dao.upsert(job.copy(status = ImportStatus.SAVED, resultRecipeId = recipeId))
        notifications.clear(id)
        // A book read as one recipe is done with its files; one with a checklist waits for its last recipe.
        if (job.kind.isBook && job.candidatesJson == null) books.delete(id)
        job.parentJobId?.let { settleBook(dao, books, it) }
        releasePdf(dao, books, job)
    }

    /** A cookbook's checklist, renamed by the user. */
    suspend fun renameBook(id: String, title: String) {
        val job = dao.job(id) ?: return
        dao.upsert(job.copy(bookTitle = title.trim().ifBlank { null }))
    }

    /**
     * "Import N recipes" on a cookbook's checklist (IMP-8): each picked recipe becomes its own import, with the book and
     * its page, under the cookbook's card. The rules read what they can at once; the rest go to an AI one at a time
     * when one is set up, and without one their words go to review as they are.
     */
    suspend fun importRecipes(id: String, picked: Set<Int>, bookTitle: String?) {
        val book = dao.job(id)?.takeIf { it.status == ImportStatus.CANDIDATES_READY } ?: return
        val candidates = book.toModel().candidates
        val texts = books.recipes(id)
        val title = bookTitle?.trim()?.ifBlank { null }
        val platform = when (book.kind) {
            ImportKind.PDF -> SourcePlatform.PDF
            ImportKind.IMAGE -> SourcePlatform.PHOTO
            else -> SourcePlatform.TEXT
        }
        val withAi = ai.available()
        val now = clock.now()
        var asked = false
        val updated = candidates.mapIndexed { i, candidate ->
            val text = texts.getOrNull(i)
            if (i !in picked || candidate.childId != null || text == null) return@mapIndexed candidate
            val found = FoundRecipe(candidate.title, candidate.firstPage, candidate.lastPage, text, candidate.sure)
            val base = Cookbooks.base(title, found, platform, text)
            val child = ImportJobEntity(
                id = UUID.randomUUID().toString(),
                createdAt = now + i,
                kind = ImportKind.TEXT,
                input = text,
                platform = platform,
                status = ImportStatus.READY_FOR_REVIEW,
                parentJobId = id,
                runStartedAt = now,
            )
            val row = childRow(child, Cookbooks.read(text, base), base, text, withAi)
            if (row.status != ImportStatus.READY_FOR_REVIEW) asked = true
            dao.upsert(row)
            candidate.copy(childId = row.id)
        }
        dao.upsert(book.copy(bookTitle = title, candidatesJson = encodeCandidates(updated)))
        notifications.clear(id)
        if (asked) scheduler.schedule(0L)
    }

    /**
     * One picked recipe's import: ready for review, queued to fetch its picture (recipe JSON, IMP-14), or waiting for an
     * AI when the rules can't read it and one is set up.
     */
    private fun childRow(child: ImportJobEntity, outcome: ImportOutcome, base: RecipeDraft, text: String, withAi: Boolean): ImportJobEntity =
        when (outcome) {
            is ImportOutcome.Ready -> if (fetchesPicture(outcome.draft, text, online)) {
                child.copy(status = ImportStatus.QUEUED, draftJson = encode(outcome.draft))
            } else {
                child.copy(draftJson = encode(outcome.draft))
            }
            is ImportOutcome.NeedsAi -> if (withAi) {
                val status = if (online.isOnline()) ImportStatus.QUEUED else ImportStatus.WAITING_NETWORK
                child.copy(status = status, aiStep = outcome.step, aiInput = outcome.text, draftJson = encode(outcome.base))
            } else {
                child.copy(draftJson = encode(outcome.base))
            }
            else -> child.copy(draftJson = encode(base))
        }

    /**
     * Whenever the app comes to the front, and after a restart or an app update: anything left unfinished gets its work
     * back, and a retry Doze held back runs now. One past the 25-hour cap is stopped when the worker reaches it.
     */
    suspend fun recover() {
        val now = clock.now()
        val waiting = dao.unfinished()
        if (waiting.isEmpty()) return
        val next = waiting.minOf { it.nextTryAt ?: now }
        scheduler.schedule((next - now).coerceAtLeast(0L))
    }

    /** Queues [step] for [job] with [text] to send. */
    private suspend fun ask(job: ImportJobEntity, step: AiStep, text: String) {
        val status = if (online.isOnline()) ImportStatus.QUEUED else ImportStatus.WAITING_NETWORK
        dao.upsert(
            job.cleared().copy(
                status = status, problem = null, aiStep = step, aiInput = text, tries = 0, nextTryAt = null, runStartedAt = clock.now(),
            ),
        )
        notifications.clear(job.id)
        scheduler.schedule(0L)
    }

    private suspend fun restart(id: String, change: (ImportJobEntity) -> ImportJobEntity) {
        val job = dao.job(id) ?: return
        // A run in progress would be cut off mid-request, already counted by the service: let it finish.
        if (job.status == ImportStatus.FETCHING) return
        val status = if (online.isOnline()) ImportStatus.QUEUED else ImportStatus.WAITING_NETWORK
        // A pictures entry tries again the ones that failed.
        val input = if (job.kind == ImportKind.PICTURES) retriedPictures(job.input) else job.input
        dao.upsert(change(job.cleared()).copy(status = status, input = input, problem = null, tries = 0, nextTryAt = null, runStartedAt = clock.now()))
        notifications.clear(id)
        scheduler.schedule(0L)
    }
}

/** Discard with Undo (Forkcast's rule for anything destructive): two steps, like a recipe's delete, restore and forget. */
@Singleton
class ImportDiscards @Inject constructor(
    db: ForkbookDatabase,
    private val scheduler: ImportScheduler,
    private val covers: CoverImageStore,
    private val notifications: ImportNotifications,
    private val books: CookbookFiles,
) {
    private val dao = db.importDao()

    /** Off the page with Undo on offer: the draft and its picture stay until [forget]. Returns what [restore] needs. */
    suspend fun discard(id: String): ImportJob? {
        val job = dao.job(id) ?: return null
        dao.upsert(job.copy(status = ImportStatus.DISCARDED, nextTryAt = null))
        notifications.clear(id)
        return job.toModel()
    }

    /** Undo for [discard]: as it was, and back to work if it was waiting. */
    suspend fun restore(job: ImportJob) {
        val row = dao.job(job.id) ?: return
        // A run the discard cut short starts again rather than showing a step nothing is doing.
        val status = if (job.status == ImportStatus.FETCHING) ImportStatus.QUEUED else job.status
        dao.upsert(row.copy(status = status, nextTryAt = job.nextTryAt, phase = null, activeService = null))
        if (status in WAITING) scheduler.schedule(0L)
    }

    /** The Undo went away: nothing of the discarded entry stays. */
    suspend fun forget(id: String) {
        val job = dao.job(id)?.takeIf { it.status == ImportStatus.DISCARDED } ?: return
        job.toModel().draft?.coverPath?.let { covers.delete(it) }
        dao.upsert(job.copy(draftJson = null, aiInput = null))
        if (job.kind.isBook || job.candidatesJson != null) books.delete(id)
        job.parentJobId?.let { settleBook(dao, books, it) }
        releasePdf(dao, books, job)
    }

    /**
     * At the start of a process, when no Undo can still be on offer: what one left behind when the app closed, and
     * PDFs kept for choosing pictures that no import uses any more.
     */
    suspend fun forgetDiscarded() {
        dao.discardedWithDrafts().forEach { forget(it) }
        books.ids().filter { dao.job(it) == null && dao.usingPdf(it) == 0 }.forEach { books.delete(it) }
    }

    private companion object {
        val WAITING = setOf(ImportStatus.QUEUED, ImportStatus.WAITING_NETWORK, ImportStatus.FETCHING, ImportStatus.WAITING_AI_QUOTA)
    }
}

/** A picture a pasted recipe carries itself (Phase 8.8), saved again like every picture: its stored path, or null. */
fun interface InlinePictures {
    suspend fun save(bytes: ByteArray): String?

    companion object {
        val None = InlinePictures { null }
    }
}

/** Everything enters the queue here (IMP-1, IMP-2): saved first, so nothing is lost if the app closes or the phone is offline. */
@Singleton
@Suppress("LongParameterList") // What each way in needs; tests leave out [inlinePictures].
class ImportIntake @Inject constructor(
    db: ForkbookDatabase,
    private val scheduler: ImportScheduler,
    private val online: OnlineCheck,
    private val ai: AiTasks,
    private val books: CookbookFiles,
    private val inlinePictures: InlinePictures = InlinePictures.None,
    private val clock: Clock,
) {
    private val dao = db.importDao()

    /** What another app shared, or what was pasted: a lone link is a link, and anything else is text. */
    suspend fun add(shared: String): String {
        val text = shared.trim()
        val link = TextLinks.onlyLink(text)
        // A link with a few words around it is still that link; a recipe with a link in it is text.
        return if (link != null && text.length - link.length <= MAX_WORDS_AROUND_LINK) addLink(link) else addText(text)
    }

    private suspend fun addLink(url: String): String {
        val now = clock.now()
        val post = dao.findingSince(now - FINDING_WINDOW_MS)
        post?.let { dao.upsert(it.copy(findingSince = null)) }
        val job = ImportJobEntity(
            id = UUID.randomUUID().toString(),
            createdAt = now,
            kind = ImportKind.URL,
            input = url,
            status = if (online.isOnline()) ImportStatus.QUEUED else ImportStatus.WAITING_NETWORK,
            linkedJobId = post?.id,
            runStartedAt = now,
        )
        dao.upsert(job)
        scheduler.schedule(0L)
        return job.id
    }

    /**
     * Pasted text needs no network for the rules, so it's read at once. When they find no recipe and an AI is set up,
     * it reads the text in the background; otherwise the words go to review as they are.
     */
    private suspend fun addText(text: String): String {
        val now = clock.now()
        val job = ImportJobEntity(id = UUID.randomUUID().toString(), createdAt = now, kind = ImportKind.TEXT, input = text, status = ImportStatus.QUEUED, runStartedAt = now)
        // Two recipes or more, as from a cookbook or the AI template's JSON: the checklist, with no AI (IMP-8, IMP-14).
        val json = RecipeJson.split(text)
        val found = if (json.isEmpty()) {
            Cookbooks.split(text).map { CookbookCandidate(it.title, it.firstPage, it.lastPage, it.sure) to it.text }
        } else {
            json.mapIndexed { i, recipe -> CookbookCandidate(recipe.title ?: untitled(i)) to recipe.text }
        }
        if (found.size >= Cookbooks.CHECKLIST_FROM) {
            books.saveRecipes(job.id, found.map { it.second })
            dao.upsert(job.copy(status = ImportStatus.CANDIDATES_READY, platform = SourcePlatform.TEXT, candidatesJson = encodeCandidates(found.map { it.first })))
            return job.id
        }
        val outcome = withInlinePicture(ImportPipeline.fromText(text) as ImportOutcome.Ready, text)
        if (fetchesPicture(outcome.draft, text, online)) {
            dao.upsert(job.copy(draftJson = encode(outcome.draft)))
            scheduler.schedule(0L)
        } else if (ImportPipeline.rulesRead(text) || !ai.available()) {
            dao.upsert(job.copy(status = ImportStatus.READY_FOR_REVIEW, draftJson = encode(outcome.draft)))
        } else {
            val status = if (online.isOnline()) ImportStatus.QUEUED else ImportStatus.WAITING_NETWORK
            dao.upsert(job.copy(status = status, draftJson = encode(outcome.draft.copy(userText = text)), aiStep = AiStep.PARSE_TEXT, aiInput = text))
            scheduler.schedule(0L)
        }
        return job.id
    }

    /** Recipe JSON with its picture in it, as a data URI or base64: saved now, or marked for review when it can't be read. */
    private suspend fun withInlinePicture(outcome: ImportOutcome.Ready, text: String): ImportOutcome.Ready {
        val image = RecipeJson.items(text).firstOrNull()?.image ?: return outcome
        val bytes = (image as? JsonImage.Inline)?.bytes
        if (bytes == null && image != JsonImage.Broken) return outcome
        val path = bytes?.let { inlinePictures.save(it) }
        return ImportOutcome.Ready(outcome.draft.copy(coverPath = path, pictureFailed = path == null))
    }

    /**
     * "Write this recipe" and the Write page (DSC-4): an AI writes a recipe for [request], aimed at [aim], in
     * [language]. It runs as an import, so it gets the status card, waits for a connection or a limit, and ends in review
     * with its nutrition calculated on the phone. Only the user's tap starts it (CLAUDE.md rule 3).
     */
    suspend fun addWrite(request: String, aim: RecipeAim, language: String?): String {
        val now = clock.now()
        val words = request.trim()
        val draft = RecipeDraft(origin = Origin.AI_GENERATED, aim = aim.takeUnless { it.isEmpty }, language = language, userText = words)
        val job = ImportJobEntity(
            id = UUID.randomUUID().toString(),
            createdAt = now,
            kind = ImportKind.WRITE,
            input = words,
            status = if (online.isOnline()) ImportStatus.QUEUED else ImportStatus.WAITING_NETWORK,
            draftJson = encode(draft),
            aiStep = AiStep.WRITE,
            aiInput = words,
            runStartedAt = now,
        )
        dao.upsert(job)
        scheduler.schedule(0L)
        return job.id
    }

    /**
     * "Adapt…" (DSC-5): an AI changes the saved [recipe] toward [goal], with [aim] when it was given a calorie target.
     * Like a written recipe it runs as an import and ends in review, saved as a new recipe linked to the original.
     * [coverPath] is the draft's own copy of the original's cover. Only the user's tap starts it (CLAUDE.md rule 3).
     */
    suspend fun addAdapt(recipe: Recipe, goal: AdaptGoal, aim: RecipeAim?, coverPath: String?): String {
        val now = clock.now()
        val clean = goal.copy(words = goal.words?.trim()?.take(AdaptRecipeTask.MAX_WORDS)?.ifBlank { null })
        val job = ImportJobEntity(
            id = UUID.randomUUID().toString(),
            createdAt = now,
            kind = ImportKind.ADAPT,
            input = recipe.title,
            status = if (online.isOnline()) ImportStatus.QUEUED else ImportStatus.WAITING_NETWORK,
            draftJson = encode(ImportPipeline.adaptBase(recipe, clean, aim, coverPath)),
            aiStep = AiStep.ADAPT,
            aiInput = recipe.title,
            runStartedAt = now,
        )
        dao.upsert(job)
        scheduler.schedule(0L)
        return job.id
    }

    /**
     * A PDF from the file picker or the share sheet (IMP-8): copied into app storage at once, since the permission to
     * read it doesn't last, then read in the background with no connection needed. [name] is the file's, for the
     * cookbook's title. One too big to take on says so in Imports.
     */
    suspend fun addPdf(name: String?, open: () -> InputStream?): String {
        val now = clock.now()
        val id = UUID.randomUUID().toString()
        val job = ImportJobEntity(
            id = id,
            createdAt = now,
            kind = ImportKind.PDF,
            input = name.orEmpty(),
            platform = SourcePlatform.PDF,
            status = ImportStatus.QUEUED,
            runStartedAt = now,
            bookTitle = Cookbooks.titleFromFileName(name),
        )
        val stream = runCatching { open() }.getOrNull()
        val saved = stream != null && runCatching { books.savePdf(id, stream) }.getOrDefault(false)
        val problem = when {
            stream == null -> ImportProblem.PDF_UNREADABLE
            !saved -> ImportProblem.PDF_TOO_LARGE
            else -> null
        }
        dao.upsert(if (problem == null) job else job.copy(status = ImportStatus.FAILED, problem = problem))
        if (problem == null) scheduler.schedule(0L)
        return id
    }

    /**
     * Page photos from the camera, the gallery or the share sheet (IMP-8): each stored at once, upright and with no EXIF
     * ([CookbookFiles.savePhoto]), then read in the background with no connection needed. [bookTitle] is the
     * cookbook's name, if the user gave one. With [strict] (the camera screen), one photo that can't be read keeps
     * nothing and returns null, so the screen can say so; otherwise (a share) the readable ones go ahead, and with none
     * the import says so in Imports.
     */
    suspend fun addPhotos(bookTitle: String?, photos: List<() -> InputStream?>, strict: Boolean): String? {
        val now = clock.now()
        val id = UUID.randomUUID().toString()
        var stored = 0
        for (open in photos.take(CookbookLimits.MAX_PHOTOS)) {
            val stream = runCatching { open() }.getOrNull()
            val saved = stream != null && runCatching { books.savePhoto(id, stored, stream) }.getOrDefault(false)
            if (saved) {
                stored++
            } else if (strict) {
                books.delete(id)
                return null
            }
        }
        val job = ImportJobEntity(
            id = id,
            createdAt = now,
            kind = ImportKind.IMAGE,
            input = "",
            platform = SourcePlatform.PHOTO,
            status = ImportStatus.QUEUED,
            runStartedAt = now,
            bookTitle = bookTitle?.trim()?.ifBlank { null },
            pageCount = stored,
        )
        dao.upsert(if (stored > 0) job else job.copy(status = ImportStatus.FAILED, problem = ImportProblem.PHOTOS_UNREADABLE))
        if (stored > 0) scheduler.schedule(0L)
        return id
    }

    /** The cookbooks already in the library, most recent first, for the photo screen's suggestions. */
    suspend fun recentBooks(): List<String> = dao.recentCookbooks(RECENT_BOOKS)

    private companion object {
        const val RECENT_BOOKS = 6
        const val FINDING_WINDOW_MS = 30 * 60_000L
        const val MAX_WORDS_AROUND_LINK = 120
    }
}

/**
 * Recipe JSON with a link to its picture (IMP-14): while online it's queued, so the runner fetches the picture before
 * review; offline it goes to review without one.
 */
private fun fetchesPicture(draft: RecipeDraft, text: String, online: OnlineCheck): Boolean =
    draft.imageUrl != null && draft.coverPath == null && RecipeJson.holdsRecipe(text) && online.isOnline()

/** A recipe in pasted JSON with no name: its place in the list, which the user sees in the checklist. */
private fun untitled(index: Int) = "#${index + 1}"

private val DraftJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = false
}

private val AttemptsSerializer = ListSerializer(AttemptRecord.serializer())

private val CandidatesSerializer = ListSerializer(CookbookCandidate.serializer())

internal fun encodeCandidates(candidates: List<CookbookCandidate>): String = DraftJson.encodeToString(CandidatesSerializer, candidates)

internal fun decodeCandidates(json: String): List<CookbookCandidate> =
    runCatching { DraftJson.decodeFromString(CandidatesSerializer, json) }.getOrDefault(emptyList())

/** The targets "Make it fit" names, kept in the job's correction field between the tap and the run: "ENERGY_KCAL,PROTEIN_G". */
internal fun encodeMisses(misses: Set<NutrientKey>): String = misses.joinToString(",") { it.name }

internal fun decodeMisses(text: String?): Set<NutrientKey> =
    text.orEmpty().split(',').mapNotNull { name -> NutrientKey.entries.firstOrNull { it.name == name.trim() } }.toSet()

internal fun encode(draft: RecipeDraft): String = DraftJson.encodeToString(RecipeDraft.serializer(), draft)

/** A draft as a JSON object, for a backup's recipes waiting for review (Phase 8.12). */
internal fun draftToJson(draft: RecipeDraft): JsonObject = DraftJson.encodeToJsonElement(RecipeDraft.serializer(), draft).jsonObject

/** A backup's draft; null when it can't be read (a newer app's value this one doesn't know). */
internal fun draftFromJson(json: JsonObject): RecipeDraft? = runCatching { DraftJson.decodeFromJsonElement(RecipeDraft.serializer(), json) }.getOrNull()

/** A stored draft, or null when there's none or it can't be read. */
internal fun decodeDraft(json: String?): RecipeDraft? = json?.let { runCatching { DraftJson.decodeFromString(RecipeDraft.serializer(), it) }.getOrNull() }

internal fun encodeAttempts(attempts: List<AttemptRecord>): String = DraftJson.encodeToString(AttemptsSerializer, attempts)

/** An unreadable log reads as empty: it's for troubleshooting, never worth failing over. */
internal fun decodeAttempts(json: String): List<AttemptRecord> = runCatching { DraftJson.decodeFromString(AttemptsSerializer, json) }.getOrDefault(emptyList())

internal fun ImportJobEntity.toModel() = ImportJob(
    id = id,
    createdAt = createdAt,
    kind = kind,
    input = input,
    platform = platform,
    status = status,
    draft = decodeDraft(draftJson),
    problem = problem,
    tries = tries,
    nextTryAt = nextTryAt,
    linkedJobId = linkedJobId,
    resultRecipeId = resultRecipeId,
    aiStep = aiStep,
    attempts = decodeAttempts(attemptsJson),
    runStartedAt = runStartedAt,
    phase = phase,
    phaseSince = phaseSince,
    activeService = activeService,
    aiError = aiError,
    aiErrorDetail = aiErrorDetail,
    aiErrorService = aiErrorService,
    candidates = candidatesJson?.let(::decodeCandidates).orEmpty(),
    parentJobId = parentJobId,
    bookTitle = bookTitle,
    pagesRead = pagesRead,
    pageCount = pageCount,
    pictures = if (kind == ImportKind.PICTURES) decodePictures(input) else emptyList(),
)

/**
 * A cookbook whose imported recipes are all saved or discarded has done its job: its card goes, and its files with
 * it. Recipes left unticked go too; the PDF can be imported again for them.
 */
internal suspend fun settleBook(dao: ImportDao, books: CookbookFiles, id: String) {
    val book = dao.job(id)?.takeIf { it.status == ImportStatus.CANDIDATES_READY } ?: return
    val children = dao.children(id)
    if (children.isEmpty() || children.any { it.status != ImportStatus.SAVED && it.status != ImportStatus.DISCARDED }) return
    dao.upsert(book.copy(status = ImportStatus.SAVED))
    books.delete(id)
}

/** Is this draft already in the library (IMP-10)? */
@Singleton
class DuplicateFinder @Inject constructor(db: ForkbookDatabase) {
    private val dao = db.importDao()

    /** The id of a recipe with the same link, or the same title and mostly the same ingredients. */
    suspend fun find(draft: RecipeDraft): String? {
        // An adapted recipe is meant to sit beside its original, with the same source.
        if (draft.parentRecipeId != null) return null
        val url = draft.sourceUrl
        if (url != null) {
            val key = Duplicates.linkKey(url)
            dao.recipesWithLinks().firstOrNull { Duplicates.linkKey(it.sourceUrl) == key }?.let { return it.id }
        }
        val title = draft.title ?: return null
        val lines = Duplicates.ingredientTexts(draft.ingredients)
        return dao.recipeTitles().firstOrNull { row -> Duplicates.sameRecipe(title, lines, row.title, dao.ingredientLines(row.id)) }?.id
    }
}
