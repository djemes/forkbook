package app.forkbook.core.importer

import java.net.URI
import java.net.URISyntaxException

/** Where a recipe's video lives (Phase 8.15). Shown as the card's source label and its "Open in …". */
enum class VideoHost { YOUTUBE, VIMEO, FILE, INSTAGRAM, TIKTOK, FACEBOOK, WEB }

/**
 * A recipe's video link, read (Phase 8.15). Videos are played from where they are, never downloaded: YouTube and Vimeo
 * in their own embedded players, a video file by the app's player, anything else opened in its app or the browser.
 */
sealed interface VideoLink {
    /** The link that's stored and opened: for YouTube and Vimeo, their own watch link. */
    val url: String
    val host: VideoHost

    /** Whether it plays inside Forkbook. */
    val playsInApp: Boolean get() = this !is Page

    data class YouTube(val id: String, val startSeconds: Int? = null) : VideoLink {
        override val url: String get() = "https://www.youtube.com/watch?v=$id" + (startSeconds?.let { "&t=${it}s" } ?: "")
        override val host: VideoHost get() = VideoHost.YOUTUBE

        /** YouTube's own picture of the video, 4:3 with the 16:9 frame inside it; needs no key. */
        val thumbnailUrl: String get() = "https://i.ytimg.com/vi/$id/hqdefault.jpg"
    }

    /** [hash] is an unlisted video's private part, which its link needs. */
    data class Vimeo(val id: String, val hash: String? = null, val startSeconds: Int? = null) : VideoLink {
        override val url: String get() = "https://vimeo.com/$id" + (hash?.let { "/$it" } ?: "") + (startSeconds?.let { "#t=${it}s" } ?: "")
        override val host: VideoHost get() = VideoHost.VIMEO

        /**
         * Vimeo's player, with Do Not Track on: no cookies or viewing data kept for this view. The title, byline and
         * portrait are off (Vimeo's documented embed parameters, for every video); the recipe already says what it is.
         */
        fun embedUrl(start: Int?): String = buildString {
            append("https://player.vimeo.com/video/").append(id).append("?dnt=1&playsinline=1&autoplay=1&title=0&byline=0&portrait=0")
            hash?.let { append("&h=").append(it) }
            (start ?: startSeconds)?.takeIf { it > 0 }?.let { append("#t=").append(it).append('s') }
        }
    }

    /** A video file over HTTPS (an `.mp4`), streamed by the app's own player. */
    data class File(override val url: String) : VideoLink {
        override val host: VideoHost get() = VideoHost.FILE
    }

    /** Anything else: opened in its app or the browser. [site] is the address's name without `www.`. */
    data class Page(override val url: String, override val host: VideoHost, val site: String) : VideoLink
}

/** What the editor's Video link field holds. */
sealed interface VideoCheck {
    data object Empty : VideoCheck

    /** Not a web link. */
    data object Invalid : VideoCheck

    data class Ok(val link: VideoLink) : VideoCheck
}

/** Reads video links (Phase 8.15). Pure, so every shape is tested with no network. */
object VideoLinks {

    /** [text] as a video link, or null when it isn't an http or https link. */
    fun parse(text: String?): VideoLink? {
        val trimmed = text?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_LENGTH && it.none(Char::isWhitespace) } ?: return null
        val withScheme = if (SCHEME.containsMatchIn(trimmed)) trimmed else "https://$trimmed"
        val uri = try {
            URI(withScheme)
        } catch (_: URISyntaxException) {
            return null
        }
        val scheme = uri.scheme?.lowercase()
        val host = uri.host?.lowercase()?.removeSuffix(".")
        if (scheme != "http" && scheme != "https") return null
        if (host.isNullOrEmpty() || '.' !in host) return null
        val site = host.removePrefix("www.").removePrefix("m.")
        return youtube(uri, site) ?: vimeo(uri, site) ?: file(uri, scheme, withScheme) ?: VideoLink.Page(withScheme, pageHost(site), site)
    }

    /** What the editor shows under the field. */
    fun check(text: String): VideoCheck = when {
        text.isBlank() -> VideoCheck.Empty
        else -> parse(text)?.let { VideoCheck.Ok(it) } ?: VideoCheck.Invalid
    }

    /** The link to store for [text]: YouTube and Vimeo in their own form, anything else as written. Null when blank or not a link. */
    fun normalize(text: String?): String? = parse(text)?.url

    private fun youtube(uri: URI, site: String): VideoLink? {
        val path = uri.rawPath.orEmpty()
        val query = query(uri.rawQuery)
        val id = when {
            site == "youtu.be" -> path.removePrefix("/").substringBefore('/')
            site.endsWith("youtube.com") || site.endsWith("youtube-nocookie.com") ->
                query["v"] ?: YOUTUBE_PATH.find(path)?.groupValues?.get(1)
            else -> return null
        }
        val start = seconds(query["t"] ?: query["start"] ?: uri.rawFragment?.removePrefix("t="))
        return if (id != null && YOUTUBE_ID.matches(id)) {
            VideoLink.YouTube(id, start)
        } else {
            VideoLink.Page(uri.toString(), VideoHost.YOUTUBE, site)
        }
    }

    private fun vimeo(uri: URI, site: String): VideoLink? {
        if (site != "vimeo.com" && !site.endsWith(".vimeo.com")) return null
        val parts = uri.rawPath.orEmpty().split('/').filter { it.isNotEmpty() }
        val idAt = parts.indexOfFirst { VIMEO_ID.matches(it) }
        val start = seconds(uri.rawFragment?.removePrefix("t="))
        if (idAt < 0 || parts.first() in VIMEO_LISTS) return VideoLink.Page(uri.toString(), VideoHost.VIMEO, site)
        val hash = query(uri.rawQuery)["h"] ?: parts.getOrNull(idAt + 1)?.takeIf { VIMEO_HASH.matches(it) }
        return VideoLink.Vimeo(parts[idAt], hash, start)
    }

    /** Only over HTTPS: the app never fetches plain http (CLAUDE.md rule 5). Such a link opens in the browser instead. */
    private fun file(uri: URI, scheme: String, url: String): VideoLink? {
        val ending = uri.rawPath.orEmpty().substringAfterLast('/').substringAfterLast('.', "").lowercase()
        return if (scheme == "https" && ending in FILE_ENDINGS) VideoLink.File(url) else null
    }

    private fun pageHost(site: String): VideoHost = when {
        site == "instagram.com" || site.endsWith(".instagram.com") -> VideoHost.INSTAGRAM
        site == "tiktok.com" || site.endsWith(".tiktok.com") -> VideoHost.TIKTOK
        site == "facebook.com" || site.endsWith(".facebook.com") || site == "fb.watch" -> VideoHost.FACEBOOK
        else -> VideoHost.WEB
    }

    private fun query(raw: String?): Map<String, String> = raw.orEmpty().split('&').mapNotNull { part ->
        val key = part.substringBefore('=')
        val value = part.substringAfter('=', "")
        if (key.isEmpty() || value.isEmpty()) null else key to value
    }.toMap()

    /** "90", "90s", "1m30s" or "1h2m3s" as seconds. */
    internal fun seconds(text: String?): Int? {
        val t = text?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        t.toIntOrNull()?.let { return it.takeIf { s -> s > 0 } }
        val match = DURATION.matchEntire(t) ?: return null
        val (h, m, s) = match.destructured
        val total = (h.toIntOrNull() ?: 0) * HOUR + (m.toIntOrNull() ?: 0) * MINUTE + (s.toIntOrNull() ?: 0)
        return total.takeIf { it > 0 }
    }

    private val SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*://")
    private val YOUTUBE_ID = Regex("[A-Za-z0-9_-]{11}")
    private val YOUTUBE_PATH = Regex("^/(?:shorts|embed|live|v|e)/([A-Za-z0-9_-]{11})")
    private val VIMEO_ID = Regex("\\d{3,12}")
    private val VIMEO_HASH = Regex("[0-9a-f]{6,20}")

    /** Vimeo pages whose number isn't one video's. */
    private val VIMEO_LISTS = setOf("showcase", "album", "event", "ondemand", "user", "manage")
    private val DURATION = Regex("(?:(\\d+)h)?(?:(\\d+)m)?(?:(\\d+)s)?")
    private val FILE_ENDINGS = setOf("mp4", "m4v", "webm", "mov", "mkv", "3gp")
    private const val MAX_LENGTH = 2_000
    private const val HOUR = 3600
    private const val MINUTE = 60
}
