package app.forkbook.core.data.imports

import app.forkbook.core.importer.RecipePage
import app.forkbook.core.network.Fetched
import app.forkbook.core.network.PageClient
import javax.inject.Inject
import javax.inject.Singleton

/** What looking for a recipe's video on its source page found (Phase 8.15). */
sealed interface FoundVideo {
    /** [url] as it's stored: YouTube and Vimeo as their watch links. */
    data class Found(val url: String) : FoundVideo

    /** The page opened and has no video of the recipe's own. */
    data object None : FoundVideo

    /** No connection. */
    data object Offline : FoundVideo

    /** The site couldn't be reached or turned Forkbook away. */
    data object PageUnavailable : FoundVideo
}

/**
 * "Find video" in the editor and in review (owner, 2026-11-10): the recipe's source page read again, for that recipe
 * alone and only when the user taps it, with the same rules as an import ([RecipePage], no AI). A post that is a video
 * (YouTube, TikTok, a reel) is its own video, with no request.
 */
@Singleton
class VideoFinder @Inject constructor(private val pages: PageClient, private val online: OnlineCheck) {

    suspend fun find(sourceUrl: String): FoundVideo {
        ImportPipeline.postVideo(sourceUrl)?.let { return FoundVideo.Found(it) }
        if (!online.isOnline()) return FoundVideo.Offline
        return when (val fetched = pages.page(sourceUrl)) {
            is Fetched.Ok -> RecipePage.read(fetched.value.html, fetched.value.url).video?.let { FoundVideo.Found(it) } ?: FoundVideo.None
            Fetched.Unreachable -> if (online.isOnline()) FoundVideo.PageUnavailable else FoundVideo.Offline
            else -> FoundVideo.PageUnavailable
        }
    }
}
