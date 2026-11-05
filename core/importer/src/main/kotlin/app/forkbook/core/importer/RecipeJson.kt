package app.forkbook.core.importer

import app.forkbook.core.model.Origin
import app.forkbook.core.model.RecipeDraft
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Recipe JSON pasted as text or in a file (IMP-14, IMP-16): Forkbook's own shape, which the AI template asks for
 * ([ForkbookRecipeJson], Phase 8.10), or schema.org `Recipe` JSON, read with the same rules as a page's JSON-LD
 * ([JsonLdRecipe]). Code fences and words around the JSON are tolerated, and every recipe in it is read, not only the
 * first. Pasted text is untrusted: nothing here follows a link or runs anything.
 *
 * Who wrote pasted JSON can't be known, so it never brings nutrition numbers (rule 2): they're calculated here, as for
 * any recipe. A recipe the AI template's answer marks ([ForkbookRecipeJson.AI_FIELD], or the older template's
 * [MARKER]) was converted by an AI chat, and is labeled so (rule 14).
 */
object RecipeJson {
    /** The field the first AI template (Phase 8.4) asked the AI chat to keep in every schema.org recipe; still read. */
    const val MARKER = "forkbookTemplate"

    /** One recipe's JSON, for the checklist a paste of several makes: [title] to show, [text] to read again on import. */
    data class Found(val title: String?, val text: String)

    /**
     * One recipe and its picture, which can be a link, the picture itself, or a file's name in a zip (Phase 8.8).
     * [pdfPage]: the page of a PDF with its picture, for recipes an AI chat read from a cookbook's PDF (Phase 8.10).
     */
    class Item(val draft: RecipeDraft, val image: JsonImage?, val pdfPage: Int? = null)

    /** Every recipe in [text], in order; empty when it holds no recipe JSON. */
    fun read(text: String): List<RecipeDraft> = nodes(text).map { it.draft() }

    /**
     * Every recipe in [text] with its picture, for a file's checklist. [maxChars]: a file may be bigger than a paste,
     * since its pictures can be in it.
     */
    fun items(text: String, maxChars: Int = MAX_CHARS): List<Item> = nodes(text, maxChars).map { it.item() }

    /** Each recipe in [text] as JSON of its own, so one picked from a checklist reads back as itself. */
    fun split(text: String): List<Found> = nodes(text).map { Found(it.draft().title, it.text()) }

    /** How many recipes [text] holds. */
    fun count(text: String): Int = nodes(text).size

    /** Whether [text] holds recipe JSON. */
    fun holdsRecipe(text: String, maxChars: Int = MAX_CHARS): Boolean = nodes(text, maxChars).isNotEmpty()

    /** One recipe found, in either shape. */
    private sealed interface Node {
        fun draft(): RecipeDraft
        fun item(): Item
        fun text(): String
    }

    private class Forkbook(val node: ForkbookRecipeJson.Node) : Node {
        override fun draft() = ForkbookRecipeJson.draft(node)
        override fun item() = Item(draft(), ForkbookRecipeJson.image(node), ForkbookRecipeJson.pdfPage(node))
        override fun text() = ForkbookRecipeJson.single(node)
    }

    private class Schema(val node: JsonObject) : Node {
        override fun draft(): RecipeDraft {
            // The picture is read on its own: as base64 it can be millions of characters, which the text rules needn't see.
            val read = JsonLdRecipe.draft(JsonObject(node - "image"))
            return read.copy(
                sourceUrl = JsonLdRecipe.text(node["url"])?.takeIf(::isWebLink),
                imageUrl = (firstImage(node["image"]) as? JsonImage.Web)?.url,
                statedNutritionJson = null,
                origin = if (node.containsKey(MARKER)) Origin.AI_CONVERTED else null,
            )
        }

        override fun item() = Item(draft(), firstImage(node["image"]))
        override fun text() = node.toString()
    }

    /** The first picture in `image`: a string, a list, or an `ImageObject` with its `url` or `contentUrl`. */
    private fun firstImage(element: JsonElement?): JsonImage? = when (element) {
        is JsonArray -> element.firstNotNullOfOrNull(::firstImage)
        is JsonObject -> firstImage(element["url"]) ?: firstImage(element["contentUrl"])
        is JsonPrimitive -> if (element.isString) JsonImage.of(element.content) else null
        else -> null
    }

    /** The recipe objects in [text]: inside code fences when there are any, else the JSON among the words. */
    private fun nodes(text: String, maxChars: Int = MAX_CHARS): List<Node> {
        if (text.length > maxChars || text.none { it == '{' }) return emptyList()
        val blocks = FENCE.findAll(text).map { it.groupValues[1] }.toList().ifEmpty { listOf(text) }
        return blocks.flatMap { block -> parse(block)?.let(::recipesIn).orEmpty() }.take(MAX_RECIPES)
    }

    /** The JSON in [block], from its first `{` or `[` to the last matching close; words before and after are skipped. */
    private fun parse(block: String): JsonElement? = OPENERS
        .mapNotNull { (open, close) ->
            val start = block.indexOf(open).takeIf { it >= 0 } ?: return@mapNotNull null
            val end = block.lastIndexOf(close).takeIf { it > start } ?: return@mapNotNull null
            start to end
        }
        .sortedBy { it.first }
        .firstNotNullOfOrNull { (start, end) -> runCatching { JsonLdRecipe.json.parseToJsonElement(block.substring(start, end + 1)) }.getOrNull() }

    /**
     * Forkbook's own shape first, then typed `Recipe` objects; an AI chat that left out `@type` still wrote ingredient
     * lists.
     */
    private fun recipesIn(root: JsonElement): List<Node> = ForkbookRecipeJson.recipes(root)?.map(::Forkbook) ?: JsonLdRecipe.recipes(root).ifEmpty {
        when (root) {
            is JsonObject -> listOf(root)
            is JsonArray -> root.filterIsInstance<JsonObject>()
            else -> emptyList()
        }.filter { it.containsKey("recipeIngredient") }
    }.map(::Schema)

    private fun isWebLink(url: String): Boolean = url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)

    private val FENCE = Regex("```[A-Za-z]*\\s*\\n(.*?)```", RegexOption.DOT_MATCHES_ALL)
    private val OPENERS = listOf('{' to '}', '[' to ']')

    /** A long cookbook's worth; pasted text past this isn't read as JSON. */
    const val MAX_CHARS = 2_000_000

    /** Recipe JSON in a file, pictures and all: past this, a zip with the pictures beside it is the way (Phase 8.8). */
    const val MAX_FILE_CHARS = 24 * 1024 * 1024
    private const val MAX_RECIPES = 500
}
