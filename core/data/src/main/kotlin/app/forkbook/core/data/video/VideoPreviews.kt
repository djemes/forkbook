package app.forkbook.core.data.video

import android.content.Context
import app.forkbook.core.importer.VideoLink
import app.forkbook.core.network.Fetched
import app.forkbook.core.network.PageClient
import app.forkbook.core.network.SocialClient
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What a recipe's video card shows before Play (Phase 8.15): YouTube's or Vimeo's picture of the video, its title, and
 * whether its uploader lets it play inside other apps.
 */
data class VideoPreview(val thumbnail: File?, val title: String?, val embeddable: Boolean)

/** Where a preview is. */
sealed interface PreviewResult {
    data class Ready(val preview: VideoPreview) : PreviewResult

    /** No connection, or the service didn't answer: the card shows a plain play button. */
    data object Unavailable : PreviewResult
}

/**
 * Video previews (Phase 8.15). Asked only by a screen showing a recipe that has the video, and only while "Show video
 * previews" is on, so nothing is fetched in the background. Pictures are kept in the cache folder, which Android may
 * empty and backups never hold; answers are kept in memory until the app closes. Video files and other pages get no
 * preview: nothing is fetched for them before Play.
 */
@Singleton
class VideoPreviews @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val social: SocialClient,
    private val pages: PageClient,
) {
    private val known = ConcurrentHashMap<String, VideoPreview>()

    suspend fun preview(link: VideoLink): PreviewResult {
        if (link !is VideoLink.YouTube && link !is VideoLink.Vimeo) return PreviewResult.Unavailable
        known[link.url]?.let { cached -> return PreviewResult.Ready(cached) }
        val info = when (val asked = social.videoInfo(link.url, vimeo = link is VideoLink.Vimeo)) {
            is Fetched.Ok -> asked.value
            else -> return PreviewResult.Unavailable
        }
        val pictureUrl = (link as? VideoLink.YouTube)?.thumbnailUrl ?: info.thumbnail
        val picture = pictureUrl?.takeIf { info.embeddable || link is VideoLink.YouTube }?.let { picture(it) }
        return VideoPreview(picture, info.title, info.embeddable).also { known[link.url] = it }.let { PreviewResult.Ready(it) }
    }

    /** What's known already, with no request: for the first frame of a card shown again. */
    fun cached(link: VideoLink): VideoPreview? = known[link.url]

    private suspend fun picture(url: String): File? = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, DIR).apply { mkdirs() }
        val file = File(dir, name(url))
        if (file.isFile && file.length() > 0) return@withContext file
        val bytes = pages.image(url)?.takeIf { it.isNotEmpty() } ?: return@withContext null
        runCatching { file.writeBytes(bytes) }.getOrNull()?.let { file }
    }

    private fun name(url: String): String =
        MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }.take(NAME_LENGTH) + ".jpg"

    private companion object {
        const val DIR = "video-previews"
        const val NAME_LENGTH = 32
    }
}
