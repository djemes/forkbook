package app.forkbook.core.network

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.request
import io.ktor.http.ContentType
import io.ktor.http.charset
import io.ktor.http.contentType
import io.ktor.utils.io.readRemaining
import kotlinx.io.readByteArray
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.URI

/** What came of asking a site for something. */
sealed interface Fetched<out T> {
    data class Ok<T>(val value: T) : Fetched<T>

    /** A connection or server problem: worth another try. */
    data object Unreachable : Fetched<Nothing>

    /** The site said no, or it's gone: another try won't help. */
    data object Refused : Fetched<Nothing>

    /** It answered with something that isn't a page. */
    data object NotAPage : Fetched<Nothing>
}

/** A page's text, and where it ended up after redirects. */
data class Page(val html: String, val url: String)

/**
 * Reads pages the user shared (planning/ARCHITECTURE.md §5): at most [MAX_BYTES], no JavaScript, and links that start
 * as http move to https (CLAUDE.md rule 5). Only ever called with a link the user gave, or one found in their text.
 */
class PageClient(private val client: HttpClient) {

    suspend fun page(url: String): Fetched<Page> = fetch(url) { response ->
        if (!isPage(response.contentType())) {
            Fetched.NotAPage
        } else {
            val bytes = read(response, MAX_BYTES)
            val charset = runCatching { response.charset() }.getOrNull() ?: Charsets.UTF_8
            Fetched.Ok(Page(String(bytes, charset), response.request.url.toString()))
        }
    }

    private fun isPage(type: ContentType?): Boolean =
        type == null || type.match(ContentType.Text.Any) || type.match(ContentType.Application.Xml) || type.contentSubtype == "xhtml+xml"

    /** A cover picture, or null when it can't be had: a recipe is fine without one. */
    suspend fun image(url: String): ByteArray? {
        val found = fetch(url) { response ->
            if (response.contentType()?.match(ContentType.Image.Any) == false) Fetched.NotAPage else Fetched.Ok(read(response, MAX_IMAGE_BYTES))
        }
        return (found as? Fetched.Ok)?.value
    }

    private suspend fun <T> fetch(url: String, read: suspend (HttpResponse) -> Fetched<T>): Fetched<T> = try {
        val response = client.get(https(url))
        val status = response.status.value
        when {
            status in OK -> read(response)
            status == TOO_MANY_REQUESTS || status >= SERVER_ERROR -> Fetched.Unreachable
            else -> Fetched.Refused
        }
    } catch (_: IOException) {
        Fetched.Unreachable
    } catch (_: InsecureRequestException) {
        Fetched.Refused
    }

    private suspend fun read(response: HttpResponse, limit: Long): ByteArray =
        response.bodyAsChannel().readRemaining(limit).readByteArray()

    private companion object {
        val OK = 200..299
        const val TOO_MANY_REQUESTS = 429
        const val SERVER_ERROR = 500

        /** More than any page's recipe data needs: a longer page is read up to here. */
        const val MAX_BYTES = 3L * 1024 * 1024
        const val MAX_IMAGE_BYTES = 10L * 1024 * 1024

        fun https(url: String): String = if (url.startsWith("http://", ignoreCase = true)) "https://" + url.substring("http://".length) else url
    }
}

/** What a social post says about itself. */
data class PostInfo(val title: String?, val author: String?, val thumbnail: String?)

@Serializable
private data class OembedDto(
    val title: String? = null,
    @SerialName("author_name") val author: String? = null,
    @SerialName("thumbnail_url") val thumbnail: String? = null,
    /** Vimeo's: 403 when the uploader allows the video only on their own sites. */
    @SerialName("domain_status_code") val domainStatus: Int? = null,
)

/**
 * What a video's own service says about it (Phase 8.15): its title and picture, and whether its uploader lets it play
 * inside other apps. [embeddable] false also covers a private or removed video: either way it opens on its own site.
 */
data class VideoInfo(val title: String?, val thumbnail: String?, val embeddable: Boolean)

/** The key is a secret, read only when a video needs it (CLAUDE.md rule 6). */
fun interface YoutubeKeyProvider {
    suspend fun key(): String?
}

/** The public, keyless oEmbed endpoints for TikTok and YouTube, and YouTube's Data API when the user added a key. */
class SocialClient(private val client: HttpClient, private val youtubeKey: YoutubeKeyProvider) {

    suspend fun tiktok(url: String): Fetched<PostInfo> = oembed("https://www.tiktok.com/oembed", url)

    suspend fun youtube(url: String): Fetched<PostInfo> = oembed("https://www.youtube.com/oembed", url)

    /**
     * A recipe video's title, picture and whether it plays here, from YouTube's or Vimeo's keyless oEmbed (Phase 8.15).
     * Only for a recipe that has the video, and only while "Show video previews" is on. YouTube answers 401 for a video
     * whose uploader turned embedding off; Vimeo 403, or a 403 domain status, for one kept to the uploader's sites.
     */
    suspend fun videoInfo(url: String, vimeo: Boolean): Fetched<VideoInfo> = try {
        val endpoint = if (vimeo) "https://vimeo.com/api/oembed.json" else "https://www.youtube.com/oembed"
        val response = client.get(endpoint) {
            parameter("url", url)
            parameter("format", "json")
        }
        val status = response.status.value
        when {
            status == OK -> {
                val dto = LenientJson.decodeFromString<OembedDto>(response.body<String>())
                Fetched.Ok(VideoInfo(dto.title, dto.thumbnail, embeddable = dto.domainStatus != FORBIDDEN))
            }
            status >= SERVER_ERROR || status == TOO_MANY_REQUESTS -> Fetched.Unreachable
            else -> Fetched.Ok(VideoInfo(null, null, embeddable = false))
        }
    } catch (_: IOException) {
        Fetched.Unreachable
    } catch (_: kotlinx.serialization.SerializationException) {
        Fetched.Refused
    }

    /** A video's description, or null with no key, or when it can't be had. The title from oEmbed still works. */
    suspend fun youtubeDescription(videoId: String): String? {
        val key = youtubeKey.key()?.takeIf { it.isNotBlank() } ?: return null
        return try {
            val response = client.get("https://www.googleapis.com/youtube/v3/videos") {
                parameter("part", "snippet")
                parameter("id", videoId)
                parameter("key", key)
            }
            if (response.status.value != OK) return null
            NetworkJson.decodeFromString<VideosDto>(response.body<String>()).items.firstOrNull()?.snippet?.description
        } catch (_: IOException) {
            null
        } catch (_: kotlinx.serialization.SerializationException) {
            null
        }
    }

    private suspend fun oembed(endpoint: String, url: String): Fetched<PostInfo> = try {
        val response = client.get(endpoint) {
            parameter("url", url)
            parameter("format", "json")
        }
        val status = response.status.value
        when {
            status == OK -> {
                val dto = LenientJson.decodeFromString<OembedDto>(response.body<String>())
                Fetched.Ok(PostInfo(dto.title, dto.author, dto.thumbnail))
            }
            status >= SERVER_ERROR || status == TOO_MANY_REQUESTS -> Fetched.Unreachable
            else -> Fetched.Refused
        }
    } catch (_: IOException) {
        Fetched.Unreachable
    } catch (_: kotlinx.serialization.SerializationException) {
        Fetched.Refused
    }

    @Serializable
    private data class VideosDto(val items: List<VideoDto> = emptyList())

    @Serializable
    private data class VideoDto(val snippet: SnippetDto? = null)

    @Serializable
    private data class SnippetDto(val description: String? = null)

    private companion object {
        const val OK = 200
        const val FORBIDDEN = 403
        const val TOO_MANY_REQUESTS = 429
        const val SERVER_ERROR = 500
        val LenientJson = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }
    }
}

/** The video in a YouTube link, or null. Pure, so it's tested with no network. */
object YoutubeLinks {
    private val PATH = Regex("""^/(?:shorts|embed|live|v)/([\w-]+)""")

    fun videoId(url: String): String? {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return null
        val host = uri.host?.lowercase().orEmpty()
        val path = uri.path.orEmpty()
        return when {
            host.endsWith("youtu.be") -> path.removePrefix("/").substringBefore('/').ifEmpty { null }
            !host.endsWith("youtube.com") -> null
            else -> uri.query?.split('&')?.firstOrNull { it.startsWith("v=") }?.removePrefix("v=")?.ifEmpty { null } ?: PATH.find(path)?.groupValues?.get(1)
        }
    }
}
