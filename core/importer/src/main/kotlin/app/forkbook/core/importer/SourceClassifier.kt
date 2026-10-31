package app.forkbook.core.importer

import app.forkbook.core.model.SourcePlatform
import java.net.URI
import java.net.URISyntaxException

/** Which import path a shared link takes (ARCHITECTURE §5). Only http and https links are ever followed. */
object SourceClassifier {

    private val hosts = mapOf(
        "instagram.com" to SourcePlatform.INSTAGRAM,
        "tiktok.com" to SourcePlatform.TIKTOK,
        "youtube.com" to SourcePlatform.YOUTUBE,
        "youtu.be" to SourcePlatform.YOUTUBE,
    )

    /** The platform for [url], or null when it isn't a link the app may follow. */
    fun classify(url: String): SourcePlatform? {
        val uri = try {
            URI(url.trim())
        } catch (_: URISyntaxException) {
            return null
        }
        val scheme = uri.scheme?.lowercase()
        val host = uri.host?.lowercase()
        return when {
            scheme != "http" && scheme != "https" -> null
            host.isNullOrEmpty() -> null
            else -> hosts.entries.firstOrNull { (domain, _) -> host == domain || host.endsWith(".$domain") }?.value
                ?: SourcePlatform.WEB
        }
    }
}
