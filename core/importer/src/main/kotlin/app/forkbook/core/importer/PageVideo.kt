package app.forkbook.core.importer

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

/**
 * Finds a recipe page's own video with no AI (Phase 8.15). First the recipe's schema.org data: its `video`, a
 * `VideoObject` there or one it points to by `@id`. Then YouTube and Vimeo players on the page: one in the recipe's card,
 * or the only one in the article. Players inside ad slots, players that start by themselves with the sound off, and
 * anything in a sidebar, header or footer are someone else's video, so they're skipped. Several different videos and
 * none in the recipe card: no video, rather than a wrong one.
 *
 * Nothing here follows a link: the page is only read (planning/ARCHITECTURE.md §5).
 */
@Suppress("TooManyFunctions") // One small reader per place a video can be: schema data, players, ids, meta tags.
internal object PageVideo {

    /** The video link for the page's recipe, as it will be stored, or null. */
    fun find(document: Document): String? = fromSchema(document) ?: fromPlayers(document) ?: fromMeta(document)

    /** A `video` field of a recipe's JSON-LD: a link, a `VideoObject`, a list, or an `@id` found in [index]. */
    fun fromJson(element: JsonElement?, index: Map<String, JsonObject> = emptyMap()): String? {
        val candidates = list(element).flatMap { item ->
            when (item) {
                is JsonObject -> {
                    val node = resolve(item, index)
                    listOf("embedUrl", "contentUrl", "url").mapNotNull { text(node[it]) }
                }
                else -> listOfNotNull(text(item))
            }
        }
        val links = candidates.filter { it.startsWith("http", ignoreCase = true) || it.startsWith("//") }.map(::absolute).mapNotNull(VideoLinks::parse)
        return (links.firstOrNull { it is VideoLink.YouTube || it is VideoLink.Vimeo } ?: links.firstOrNull { it is VideoLink.File }
            ?: links.firstOrNull { it is VideoLink.Page && it.host in SOCIAL })?.url
    }

    private fun fromSchema(document: Document): String? {
        val roots = document.select("script[type*=ld+json]").mapNotNull { script ->
            val text = script.data().trim().removePrefix("<!--").removeSuffix("-->").trim().removeSuffix(";")
            runCatching { JsonLdRecipe.json.parseToJsonElement(text) }.getOrNull()
        }
        val index = buildMap { roots.forEach { collectIds(it, this) } }
        val recipe = roots.flatMap(JsonLdRecipe::recipes).maxByOrNull { list(it["recipeIngredient"] ?: it["ingredients"]).size } ?: return null
        return fromJson(recipe["video"], index)
    }

    private fun fromPlayers(document: Document): String? {
        val body = document.body() ?: return null
        val players = body.select(PLAYERS).filterNot(::isSomeoneElses).mapNotNull { element -> playerLink(element)?.let { element to it } }
        if (players.isEmpty()) return null
        players.firstOrNull { (element, _) -> element.closest(RECIPE_CARD) != null }?.let { return it.second.url }
        val inArticle = players.filter { (element, _) -> element.closest(ARTICLE) != null }.ifEmpty { players }
        return inArticle.map { it.second.url }.distinct().singleOrNull()
    }

    private fun fromMeta(document: Document): String? =
        document.select("meta[property=og:video], meta[property=og:video:url], meta[property=og:video:secure_url]")
            .mapNotNull { VideoLinks.parse(it.attr("content")) }
            .firstOrNull { it is VideoLink.YouTube || it is VideoLink.Vimeo }?.url

    /** A YouTube or Vimeo player's video: from its address, or a lazy-loading player's video id. */
    private fun playerLink(element: Element): VideoLink? {
        val id = element.attr("videoid").ifEmpty { element.attr("data-youtube-id") }
        val link = when {
            id.isNotEmpty() && element.tagName() == "lite-vimeo" -> VideoLinks.parse("https://vimeo.com/$id")
            id.isNotEmpty() -> VideoLinks.parse("https://www.youtube.com/watch?v=$id")
            else -> SOURCES.asSequence().map { element.attr(it) }.firstOrNull { it.isNotBlank() }?.let { VideoLinks.parse(absolute(it)) }
        }
        val autoplayMuted = SOURCES.any { attr ->
            val src = element.attr(attr)
            AUTOPLAY.containsMatchIn(src) && MUTED.containsMatchIn(src)
        }
        return link?.takeIf { (it is VideoLink.YouTube || it is VideoLink.Vimeo) && !autoplayMuted }
    }

    /** In an ad slot, a sidebar, a header or a footer, or a player of an ad network. */
    private fun isSomeoneElses(element: Element): Boolean {
        var node: Element? = element
        while (node != null && node.tagName() != "body") {
            val words = (node.id() + " " + node.className()).lowercase().split(' ', '\t')
            if (node.tagName() in ASIDE_TAGS || words.any(::isAdWord)) return true
            node = node.parent()
        }
        return false
    }

    private fun isAdWord(word: String): Boolean = word.isNotEmpty() && (
        word in AD_WORDS || AD_PREFIXES.any { word.startsWith(it) } || word.endsWith("-ad") || word.endsWith("-ads") ||
            word.contains("-ad-") || word.contains("_ad_") || word == "sidebar" || word.startsWith("sidebar-") ||
            word.startsWith("related") || word.contains("relatedposts") || word.contains("related-posts")
        )

    private fun absolute(link: String): String = if (link.startsWith("//")) "https:$link" else link

    private fun resolve(node: JsonObject, index: Map<String, JsonObject>): JsonObject {
        val id = text(node["@id"])
        return if (id != null && node.keys.all { it == "@id" || it == "@type" }) index[id] ?: node else node
    }

    private fun collectIds(element: JsonElement, into: MutableMap<String, JsonObject>) {
        when (element) {
            is JsonArray -> element.forEach { collectIds(it, into) }
            is JsonObject -> {
                text(element["@id"])?.takeIf { element.size > 1 }?.let { into.putIfAbsent(it, element) }
                element.values.forEach { collectIds(it, into) }
            }
            else -> Unit
        }
    }

    private fun list(element: JsonElement?): List<JsonElement> = when (element) {
        null, JsonNull -> emptyList()
        is JsonArray -> element.toList()
        else -> listOf(element)
    }

    private fun text(element: JsonElement?): String? = (element as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

    private const val PLAYERS = "iframe, lite-youtube, lite-vimeo, [data-youtube-id]"
    private val SOURCES = listOf("src", "data-src", "data-lazy-src", "data-litespeed-src", "data-rocket-src")

    /** Where recipe plugins put the recipe's own video. */
    private const val RECIPE_CARD =
        "[itemtype*=Recipe], .wprm-recipe-container, .wprm-recipe, .wprm-recipe-video, .tasty-recipes, .mv-create-card, .recipe-card, " +
            ".recipe-video, .easyrecipe, #recipe"
    private const val ARTICLE = "main, article, [role=main]"
    private val ASIDE_TAGS = setOf("aside", "header", "footer", "nav")
    private val AD_WORDS = setOf("ad", "ads", "advert", "advertisement", "sponsored", "promo", "banner")
    private val AD_PREFIXES = listOf(
        "ad-", "ad_", "ads-", "ads_", "adthrive", "adsbygoogle", "advert", "sponsor", "promo", "outbrain", "taboola", "mv-ad",
        "ezoic", "connatix", "primis", "jwplayer", "video-ad",
    )
    private val AUTOPLAY = Regex("[?&](autoplay|autopause)=1")
    private val MUTED = Regex("[?&](mute|muted|background)=1")
    private val SOCIAL = setOf(VideoHost.INSTAGRAM, VideoHost.TIKTOK, VideoHost.FACEBOOK)
}
