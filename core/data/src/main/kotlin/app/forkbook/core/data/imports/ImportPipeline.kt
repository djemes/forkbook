package app.forkbook.core.data.imports

import app.forkbook.core.importer.PostText
import app.forkbook.core.importer.RecipePage
import app.forkbook.core.importer.SourceClassifier
import app.forkbook.core.importer.TextRecipe
import app.forkbook.core.model.AiStep
import app.forkbook.core.model.ImportJob
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.DraftField
import app.forkbook.core.model.ImportProblem
import app.forkbook.core.model.RecipeDraft
import app.forkbook.core.model.SourcePlatform
import app.forkbook.core.network.Fetched
import app.forkbook.core.network.PageClient
import app.forkbook.core.network.PostInfo
import app.forkbook.core.network.SocialClient
import app.forkbook.core.network.YoutubeLinks
import app.forkbook.core.network.ai.ParsedRecipe

/** How a run of one import ended. */
sealed interface ImportOutcome {
    data class Ready(val draft: RecipeDraft) : ImportOutcome

    /** Waiting for the user: [draft] is what was found so far. */
    data class NeedsInput(val problem: ImportProblem, val draft: RecipeDraft?) : ImportOutcome

    data class Failed(val problem: ImportProblem) : ImportOutcome

    /** Couldn't reach the site: worth another try. */
    data object TryAgain : ImportOutcome

    /**
     * The rules found no recipe, and an AI might (planning/ARCHITECTURE.md §5): [step] with [text], and [base] for what's
     * known so far. Without AI, [ImportPipeline.fallback] says what happens instead, which is what happened before AI.
     */
    data class NeedsAi(val step: AiStep, val text: String, val base: RecipeDraft) : ImportOutcome
}

/**
 * One import from link to draft by rules (planning/ARCHITECTURE.md §5). When the rules find nothing, it says what an AI
 * could read ([ImportOutcome.NeedsAi]) and [ImportRunner] asks. Only links the user gave, or found in their post's own
 * text, are followed. No AI output or page content ever triggers a request.
 */
class ImportPipeline(private val pages: PageClient, private val social: SocialClient) {

    suspend fun run(job: ImportJob): ImportOutcome = when (job.kind) {
        ImportKind.TEXT -> fromText(job.input)
        // A PDF is read by [ImportRunner.readBooks]; one here has lost its pages.
        ImportKind.PDF -> ImportOutcome.Failed(ImportProblem.PDF_UNREADABLE)
        ImportKind.IMAGE -> ImportOutcome.Failed(ImportProblem.PHOTOS_UNREADABLE)
        // A written recipe is only ever an AI step; one here has lost it.
        ImportKind.WRITE -> ImportOutcome.Failed(ImportProblem.AI_FAILED)
        ImportKind.URL -> when (SourceClassifier.classify(job.input)) {
            null -> ImportOutcome.Failed(ImportProblem.NOT_A_PAGE)
            SourcePlatform.TIKTOK -> tiktok(job.input)
            SourcePlatform.INSTAGRAM -> instagram(job.input)
            SourcePlatform.YOUTUBE -> youtube(job.input)
            else -> web(job.input)
        }
    }

    private suspend fun web(url: String): ImportOutcome = when (val fetched = pages.page(url)) {
        is Fetched.Ok -> {
            val page = RecipePage.read(fetched.value.html, fetched.value.url)
            val base = RecipeDraft(
                title = page.previewTitle,
                imageUrl = page.previewImage,
                siteName = page.siteName,
                sourceUrl = fetched.value.url,
                platform = SourcePlatform.WEB,
            )
            val draft = page.draft
            when {
                draft != null -> ImportOutcome.Ready(draft)
                page.mainText.isNotBlank() -> ImportOutcome.NeedsAi(AiStep.PARSE_PAGE, page.mainText, base)
                else -> ImportOutcome.Failed(ImportProblem.NO_RECIPE)
            }
        }
        else -> problem(fetched)
    }

    private suspend fun tiktok(url: String): ImportOutcome = when (val fetched = social.tiktok(url)) {
        is Fetched.Ok -> fromPost(url, SourcePlatform.TIKTOK, fetched.value, fetched.value.title)
        else -> problem(fetched)
    }

    private suspend fun youtube(url: String): ImportOutcome = when (val fetched = social.youtube(url)) {
        is Fetched.Ok -> {
            val description = YoutubeLinks.videoId(url)?.let { social.youtubeDescription(it) }
            fromPost(url, SourcePlatform.YOUTUBE, fetched.value, description ?: fetched.value.title)
        }
        else -> problem(fetched)
    }

    private suspend fun instagram(url: String): ImportOutcome = when (val fetched = pages.page(url)) {
        is Fetched.Ok -> {
            val page = RecipePage.read(fetched.value.html, url)
            val caption = PostText.instagramCaption(page.previewText)
            val partial = RecipeDraft(sourceUrl = url, platform = SourcePlatform.INSTAGRAM, imageUrl = page.previewImage)
            if (caption == null) {
                ImportOutcome.NeedsInput(ImportProblem.CAPTION_HIDDEN, partial)
            } else {
                fromPost(url, SourcePlatform.INSTAGRAM, PostInfo(null, null, page.previewImage), caption)
            }
        }
        // Instagram often refuses anything not logged in: the caption can still be pasted.
        is Fetched.Unreachable -> ImportOutcome.TryAgain
        else -> ImportOutcome.NeedsInput(ImportProblem.CAPTION_HIDDEN, RecipeDraft(sourceUrl = url, platform = SourcePlatform.INSTAGRAM))
    }

    /** A post's text: a recipe in it, or a link to one, or else a hand from the user (IMP-4, IMP-7). */
    private suspend fun fromPost(url: String, platform: SourcePlatform, post: PostInfo, text: String?): ImportOutcome {
        val caption = text.orEmpty()
        val base = RecipeDraft(
            title = post.title?.let(TextRecipe::firstLine) ?: TextRecipe.firstLine(caption),
            author = post.author,
            imageUrl = post.thumbnail,
            sourceUrl = url,
            platform = platform,
        )
        TextRecipe.read(caption, base.title)?.let { found -> return ImportOutcome.Ready(merged(found, base)) }
        for (link in PostText.recipeLinks(caption)) {
            val fetched = pages.page(link) as? Fetched.Ok ?: continue
            RecipePage.read(fetched.value.html, fetched.value.url).draft?.let { draft ->
                return ImportOutcome.Ready(draft.copy(foundFrom = url))
            }
        }
        val withWords = base.copy(notes = caption.ifBlank { null })
        return when {
            TextRecipe.looksLikeRecipe(caption) -> ImportOutcome.NeedsAi(AiStep.PARSE_CAPTION, caption, withWords)
            caption.isNotBlank() || base.title != null -> ImportOutcome.NeedsAi(AiStep.FIND_SOURCE, caption, withWords)
            else -> ImportOutcome.NeedsInput(ImportProblem.POST_HAS_NO_RECIPE, withWords)
        }
    }

    private fun merged(found: RecipeDraft, base: RecipeDraft) = found.copy(
        title = found.title ?: base.title,
        author = base.author,
        imageUrl = base.imageUrl,
        sourceUrl = base.sourceUrl,
        platform = base.platform,
    )

    private fun problem(fetched: Fetched<*>): ImportOutcome = when (fetched) {
        Fetched.Unreachable -> ImportOutcome.TryAgain
        Fetched.Refused -> ImportOutcome.Failed(ImportProblem.REFUSED)
        else -> ImportOutcome.Failed(ImportProblem.NOT_A_PAGE)
    }

    companion object {
        /** Pasted text needs no network, so it's read at once. With no recipe in it, the words still go to review. */
        fun fromText(text: String): ImportOutcome {
            val draft = TextRecipe.read(text)?.copy(platform = SourcePlatform.TEXT)
                ?: RecipeDraft(title = TextRecipe.firstLine(text), notes = text.trim(), platform = SourcePlatform.TEXT)
            return ImportOutcome.Ready(draft)
        }

        /** Whether the rules alone find a recipe in [text]. */
        fun rulesRead(text: String): Boolean = TextRecipe.read(text) != null

        /** What happens without AI, for each step: what happened before AI (CLAUDE.md rule 19: everything works without it). */
        fun fallback(step: AiStep, base: RecipeDraft): ImportOutcome = when (step) {
            AiStep.PARSE_PAGE -> ImportOutcome.Failed(ImportProblem.NO_RECIPE)
            AiStep.PARSE_CAPTION, AiStep.FIND_SOURCE -> ImportOutcome.NeedsInput(ImportProblem.POST_HAS_NO_RECIPE, base)
            AiStep.PARSE_TEXT, AiStep.FILL, AiStep.CORRECT -> ImportOutcome.Ready(base)
            // Nothing was written: there's nothing to review. [ImportRunner] says why.
            AiStep.WRITE -> ImportOutcome.Failed(ImportProblem.AI_FAILED)
            // The recipe goes back to review as it was.
            AiStep.FIT -> ImportOutcome.Ready(base)
        }

        /**
         * An AI's reading on top of what was known: the source stays the source's (link, site, author, picture), and the
         * recipe is the AI's, marked with [service]. A title the source gave wins over one the AI wrote itself.
         */
        fun withAi(base: RecipeDraft, parsed: ParsedRecipe, service: String): RecipeDraft {
            val read = parsed.draft
            val aiTitle = read.title?.takeUnless { base.title != null && DraftField.TITLE in read.aiFilled }
            return base.copy(
                title = aiTitle ?: base.title,
                description = read.description ?: base.description,
                servings = read.servings,
                yieldText = read.yieldText,
                prepMin = read.prepMin,
                cookMin = read.cookMin,
                totalMin = read.totalMin,
                cuisine = read.cuisine ?: base.cuisine,
                ingredients = read.ingredients,
                steps = read.steps,
                notes = read.notes,
                aiService = service,
                aiFilled = read.aiFilled.filterNot { it == DraftField.TITLE && aiTitle == null },
            )
        }

        /** A recipe an AI wrote, on top of what the job knew: its request, aim and language stay; the recipe is the AI's. */
        fun written(base: RecipeDraft, written: RecipeDraft, service: String): RecipeDraft = base.copy(
            title = written.title,
            description = written.description,
            servings = written.servings,
            prepMin = written.prepMin,
            cookMin = written.cookMin,
            totalMin = written.totalMin,
            cuisine = written.cuisine,
            ingredients = written.ingredients,
            steps = written.steps,
            notes = written.notes,
            aiService = service,
            changes = emptyList(),
        )

        /** "Make it fit": the changed recipe in place of the old, with what changed. Everything else stays. */
        fun fitted(base: RecipeDraft, adapted: RecipeDraft, changes: List<String>, service: String): RecipeDraft =
            written(base, adapted, service).copy(
                title = adapted.title ?: base.title,
                description = adapted.description ?: base.description,
                changes = changes,
            )

        /** Text the user gave for a post that didn't say enough: it joins what's known about the post. */
        fun withText(text: String, known: RecipeDraft?): RecipeDraft {
            val read = (fromText(text) as ImportOutcome.Ready).draft
            return read.copy(
                title = read.title ?: known?.title,
                author = known?.author,
                imageUrl = known?.imageUrl,
                sourceUrl = known?.sourceUrl,
                platform = known?.platform ?: read.platform,
                userText = text.trim(),
            )
        }
    }
}
