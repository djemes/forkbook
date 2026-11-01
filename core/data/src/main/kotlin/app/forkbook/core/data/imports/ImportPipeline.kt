package app.forkbook.core.data.imports

import app.forkbook.core.importer.PostText
import app.forkbook.core.importer.RecipePage
import app.forkbook.core.importer.SourceClassifier
import app.forkbook.core.importer.TextRecipe
import app.forkbook.core.model.ImportJob
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.ImportProblem
import app.forkbook.core.model.RecipeDraft
import app.forkbook.core.model.SourcePlatform
import app.forkbook.core.network.Fetched
import app.forkbook.core.network.PageClient
import app.forkbook.core.network.PostInfo
import app.forkbook.core.network.SocialClient
import app.forkbook.core.network.YoutubeLinks

/** How a run of one import ended. */
sealed interface ImportOutcome {
    data class Ready(val draft: RecipeDraft) : ImportOutcome

    /** Waiting for the user: [draft] is what was found so far. */
    data class NeedsInput(val problem: ImportProblem, val draft: RecipeDraft?) : ImportOutcome

    data class Failed(val problem: ImportProblem) : ImportOutcome

    /** Couldn't reach the site: worth another try. */
    data object TryAgain : ImportOutcome
}

/**
 * One import from link to draft, by rules with no AI (planning/ARCHITECTURE.md §5; AI joins in Phase 5). Only links the
 * user gave, or found in their post's own text, are followed. No AI output or page content ever triggers a request.
 */
class ImportPipeline(private val pages: PageClient, private val social: SocialClient) {

    suspend fun run(job: ImportJob): ImportOutcome = when (job.kind) {
        ImportKind.TEXT -> fromText(job.input)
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
            val draft = RecipePage.read(fetched.value.html, fetched.value.url).draft
            if (draft != null) ImportOutcome.Ready(draft) else ImportOutcome.Failed(ImportProblem.NO_RECIPE)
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
        return ImportOutcome.NeedsInput(ImportProblem.POST_HAS_NO_RECIPE, base.copy(notes = caption.ifBlank { null }))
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

        /** Text the user gave for a post that didn't say enough: it joins what's known about the post. */
        fun withText(text: String, known: RecipeDraft?): RecipeDraft {
            val read = (fromText(text) as ImportOutcome.Ready).draft
            return read.copy(
                title = read.title ?: known?.title,
                author = known?.author,
                imageUrl = known?.imageUrl,
                sourceUrl = known?.sourceUrl,
                platform = known?.platform ?: read.platform,
            )
        }
    }
}
