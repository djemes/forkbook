package app.forkbook.core.importer

import app.forkbook.core.model.RecipeDraft
import app.forkbook.core.model.SourcePlatform
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

/** What a fetched page holds. */
data class PageContent(
    /** The recipe, when the page has one a rule could read. */
    val draft: RecipeDraft?,
    /** The page's preview: Instagram's caption lives here. */
    val previewTitle: String?,
    val previewText: String?,
    val previewImage: String?,
    val siteName: String?,
    /** The readable text, capped, for AI in Phase 5. Never sent anywhere by this module. */
    val mainText: String,
    /** The recipe's own video on the page, found by rules (Phase 8.15). */
    val video: String? = null,
)

/** Reads a fetched page (IMP-3). Pure, so the fixture sites run with no network. */
object RecipePage {

    private const val NOISE = "script, style, noscript, svg, nav, header, footer, aside, form, iframe, [role=navigation], [aria-hidden=true]"
    private const val MAX_TEXT = 12_000

    fun read(html: String, url: String): PageContent {
        val document = Jsoup.parse(html, url)
        val siteName = meta(document, "og:site_name")
        val previewImage = meta(document, "og:image")
        val pageTitle = meta(document, "og:title") ?: document.title().ifBlank { null }
        val text = mainText(document)
        val schema = SchemaRecipe.read(document)
        val video = PageVideo.find(document)
        val draft = (schema?.takeIf { it.ingredients.isNotEmpty() } ?: TextRecipe.read(text, pageTitle?.let(TextCleaner::line)))?.let { found ->
            found.copy(
                title = found.title ?: pageTitle?.let(TextCleaner::line),
                imageUrl = found.imageUrl?.let { absolute(it, url) } ?: previewImage,
                siteName = found.siteName ?: siteName,
                sourceUrl = url,
                platform = SourcePlatform.WEB,
                videoUrl = video,
            )
        }
        return PageContent(
            draft,
            pageTitle?.let(TextCleaner::line),
            meta(document, "og:description")?.let(TextCleaner::line),
            previewImage,
            siteName,
            text,
            video,
        )
    }

    private fun meta(document: Document, property: String): String? =
        document.selectFirst("meta[property=$property], meta[name=$property]")?.attr("content")?.takeIf { it.isNotBlank() }

    /** A list-shaped text of the page's body: one line per block, so headings and items stay apart. */
    private fun mainText(document: Document): String {
        val body = document.clone().body()
        body.select(NOISE).remove()
        val root = body.selectFirst("main, article, [role=main]") ?: body
        val lines = root.select("h1, h2, h3, h4, p, li").map { TextCleaner.line(it.ownText().ifBlank { it.text() }) }.filter { it.isNotEmpty() }
        return lines.joinToString("\n").take(MAX_TEXT)
    }

    private fun absolute(link: String, base: String): String? = runCatching { java.net.URI(base).resolve(link).toString() }.getOrNull()
}

/** Links in free text, as written by people: a caption, a description, a shared message. */
object TextLinks {

    private val URL = Regex("""https?://[^\s<>"')\]]+""")
    private val TRAILING = charArrayOf('.', ',', ';', ':', '!', '?')

    /** The links in [text], first to last. Only http and https, from the text itself (planning/ARCHITECTURE.md §5). */
    fun find(text: String): List<String> = URL.findAll(text).map { it.value.trimEnd(*TRAILING) }.toList()

    /** A shared link can come with words around it ("Look at this https://..."). */
    fun onlyLink(text: String): String? = find(text).singleOrNull()
}
