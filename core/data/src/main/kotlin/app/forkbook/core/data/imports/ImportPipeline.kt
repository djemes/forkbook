package app.forkbook.core.data.imports

import app.forkbook.core.importer.PostText
import app.forkbook.core.importer.RecipeJson
import app.forkbook.core.importer.RecipePage
import app.forkbook.core.importer.SourceClassifier
import app.forkbook.core.importer.TextRecipe
import app.forkbook.core.importer.VideoHost
import app.forkbook.core.importer.VideoLink
import app.forkbook.core.importer.VideoLinks
import app.forkbook.core.model.AdaptGoal
import app.forkbook.core.model.AiStep
import app.forkbook.core.model.DraftIngredient
import app.forkbook.core.model.DraftStep
import app.forkbook.core.model.ImportJob
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.DraftField
import app.forkbook.core.model.ImportProblem
import app.forkbook.core.model.Origin
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.RecipeAim
import app.forkbook.core.model.RecipeDraft
import app.forkbook.core.model.SourcePlatform
import app.forkbook.core.model.TagKind
import app.forkbook.core.network.ai.AdaptRecipeTask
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
        // Recipe JSON queued only to fetch its picture (IMP-14): the draft is ready.
        ImportKind.TEXT -> job.draft?.takeIf { RecipeJson.holdsRecipe(job.input) }?.let { ImportOutcome.Ready(it) } ?: fromText(job.input)
        // A PDF is read by [ImportRunner.readBooks]; one here has lost its pages.
        ImportKind.PDF -> ImportOutcome.Failed(ImportProblem.PDF_UNREADABLE)
        ImportKind.IMAGE -> ImportOutcome.Failed(ImportProblem.PHOTOS_UNREADABLE)
        // A written or adapted recipe is only ever an AI step; one here has lost it.
        ImportKind.WRITE, ImportKind.ADAPT -> ImportOutcome.Failed(ImportProblem.AI_FAILED)
        // Pictures are downloaded by [PictureDownloads], never through here.
        ImportKind.PICTURES -> ImportOutcome.Failed(ImportProblem.PICTURES_FAILED)
        // Videos are looked for by [VideoSearch], never through here.
        ImportKind.VIDEOS -> ImportOutcome.Failed(ImportProblem.UNREACHABLE)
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
                videoUrl = page.video,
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
            val partial = RecipeDraft(sourceUrl = url, platform = SourcePlatform.INSTAGRAM, imageUrl = page.previewImage, videoUrl = postVideo(url))
            if (caption == null) {
                ImportOutcome.NeedsInput(ImportProblem.CAPTION_HIDDEN, partial)
            } else {
                fromPost(url, SourcePlatform.INSTAGRAM, PostInfo(null, null, page.previewImage), caption)
            }
        }
        // Instagram often refuses anything not logged in: the caption can still be pasted.
        is Fetched.Unreachable -> ImportOutcome.TryAgain
        else -> ImportOutcome.NeedsInput(ImportProblem.CAPTION_HIDDEN, RecipeDraft(sourceUrl = url, platform = SourcePlatform.INSTAGRAM, videoUrl = postVideo(url)))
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
            videoUrl = postVideo(url),
        )
        TextRecipe.read(caption, base.title)?.let { found -> return ImportOutcome.Ready(merged(found, base)) }
        for (link in PostText.recipeLinks(caption)) {
            val fetched = pages.page(link) as? Fetched.Ok ?: continue
            RecipePage.read(fetched.value.html, fetched.value.url).draft?.let { draft ->
                return ImportOutcome.Ready(draft.copy(foundFrom = url, videoUrl = draft.videoUrl ?: base.videoUrl))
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
        videoUrl = base.videoUrl,
    )

    private fun problem(fetched: Fetched<*>): ImportOutcome = when (fetched) {
        Fetched.Unreachable -> ImportOutcome.TryAgain
        Fetched.Refused -> ImportOutcome.Failed(ImportProblem.REFUSED)
        else -> ImportOutcome.Failed(ImportProblem.NOT_A_PAGE)
    }

    companion object {
        /**
         * Pasted text needs no network, so it's read at once: recipe JSON first (IMP-14), then the text rules. With no
         * recipe in it, the words still go to review.
         */
        fun fromText(text: String): ImportOutcome {
            val draft = RecipeJson.read(text).firstOrNull()?.copy(platform = SourcePlatform.TEXT)
                ?: TextRecipe.read(text)?.copy(platform = SourcePlatform.TEXT)
                ?: RecipeDraft(title = TextRecipe.firstLine(text), notes = text.trim(), platform = SourcePlatform.TEXT)
            return ImportOutcome.Ready(draft)
        }

        /**
         * A post that is itself the recipe's video (Phase 8.15): a YouTube video, a TikTok, an Instagram reel. An
         * Instagram photo post isn't one.
         */
        fun postVideo(url: String): String? {
            val link = VideoLinks.parse(url) ?: return null
            return when {
                link is VideoLink.YouTube -> link.url
                link.host == VideoHost.TIKTOK -> link.url
                link.host == VideoHost.INSTAGRAM && INSTAGRAM_VIDEO.containsMatchIn(link.url) -> link.url
                else -> null
            }
        }

        private val INSTAGRAM_VIDEO = Regex("""instagram\.com/(?:[^/]+/)?(?:reels?|tv)/""", RegexOption.IGNORE_CASE)

        /** Whether the rules alone find a recipe in [text]. */
        fun rulesRead(text: String): Boolean = RecipeJson.holdsRecipe(text) || TextRecipe.read(text) != null

        /** What happens without AI, for each step: what happened before AI (CLAUDE.md rule 19: everything works without it). */
        fun fallback(step: AiStep, base: RecipeDraft): ImportOutcome = when (step) {
            AiStep.PARSE_PAGE -> ImportOutcome.Failed(ImportProblem.NO_RECIPE)
            AiStep.PARSE_CAPTION, AiStep.FIND_SOURCE -> ImportOutcome.NeedsInput(ImportProblem.POST_HAS_NO_RECIPE, base)
            AiStep.PARSE_TEXT, AiStep.FILL, AiStep.CORRECT -> ImportOutcome.Ready(base)
            // Nothing was written: there's nothing to review. [ImportRunner] says why.
            AiStep.WRITE -> ImportOutcome.Failed(ImportProblem.AI_FAILED)
            // The recipe goes back to review as it was.
            AiStep.FIT -> ImportOutcome.Ready(base)
            // Nothing was changed: the original is already in the Library. [ImportRunner] says why.
            AiStep.ADAPT -> ImportOutcome.Failed(ImportProblem.AI_FAILED)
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

        /**
         * "Make it fit" and Adapt: the changed recipe in place of the old, with what changed added to what changed
         * before (a second "Make it fit" after Adapt lists both). What the AI left out stays as it was.
         */
        fun fitted(base: RecipeDraft, adapted: RecipeDraft, changes: List<String>, service: String): RecipeDraft {
            val timed = adapted.prepMin != null || adapted.cookMin != null || adapted.totalMin != null
            val times = if (timed) adapted else base
            return written(base, adapted, service).copy(
                title = adapted.title ?: base.title,
                description = adapted.description ?: base.description,
                prepMin = times.prepMin,
                cookMin = times.cookMin,
                totalMin = times.totalMin,
                cuisine = adapted.cuisine ?: base.cuisine,
                notes = adapted.notes ?: base.notes,
                changes = (base.changes + changes).distinct().take(AdaptRecipeTask.MAX_CHANGES),
            )
        }

        /**
         * What Adapt starts from (DSC-5): the saved [recipe] as a draft, saved as a new `AI-adapted` recipe linked to it.
         * The source stays the original's, so a cookbook's recipe stays personal (LIB-7); the source's own numbers stay
         * with the original. [coverPath] is a copy of its cover, the draft's own.
         */
        fun adaptBase(recipe: Recipe, goal: AdaptGoal, aim: RecipeAim?, coverPath: String?): RecipeDraft = RecipeDraft(
            title = recipe.title,
            description = recipe.description,
            servings = recipe.servings.takeUnless { recipe.servingsEstimated },
            yieldText = recipe.yieldText,
            prepMin = recipe.prepMin,
            cookMin = recipe.cookMin,
            totalMin = recipe.totalMin.takeIf { recipe.totalMinIsManual },
            cuisine = recipe.cuisine,
            keywords = recipe.tags.filter { it.kind == TagKind.TAG }.map { it.name },
            categories = recipe.tags.filter { it.kind == TagKind.COURSE }.map { it.name },
            ingredients = recipe.ingredients.map { DraftIngredient(it.originalText, it.groupLabel) },
            steps = recipe.steps.map { DraftStep(it.text, it.sectionLabel) },
            notes = recipe.notes,
            coverPath = coverPath,
            author = recipe.source.author,
            siteName = recipe.source.name,
            sourceUrl = recipe.source.url,
            platform = recipe.source.platform,
            videoUrl = recipe.videoUrl,
            cookbookTitle = recipe.source.cookbookTitle,
            cookbookPage = recipe.source.cookbookPage,
            origin = Origin.AI_ADAPTED,
            aim = aim?.takeUnless { it.isEmpty },
            language = recipe.language,
            parentRecipeId = recipe.id,
            parentTitle = recipe.title,
            adaptGoal = goal,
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
                videoUrl = read.videoUrl ?: known?.videoUrl,
                userText = text.trim(),
            )
        }
    }
}
