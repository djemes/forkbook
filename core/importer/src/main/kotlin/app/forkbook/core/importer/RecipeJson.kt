package app.forkbook.core.importer

import app.forkbook.core.model.Origin
import app.forkbook.core.model.RecipeDraft
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Why recipe JSON isn't read (recipe format 2, Phase 8.17). Each has its own words where it's shown. */
enum class JsonRefusal {
    /** Forkbook's own JSON from before version 2: an older AI template's answer. */
    OLDER_TEMPLATE,

    /** Forkbook's own JSON in a version this Forkbook doesn't know yet. */
    NEWER_VERSION,
}

/**
 * Recipe JSON pasted as text or in a file (IMP-14, IMP-16): Forkbook's own shape, which the AI template asks for
 * ([ForkbookRecipeJson], version 2 since Phase 8.17), or schema.org `Recipe` JSON, read with the same rules as a page's
 * JSON-LD ([JsonLdRecipe]), its ingredient lines split by the rules when the recipe is saved. Code fences and words
 * around the JSON are tolerated, and every recipe in it is read, not only the first. Pasted text is untrusted: nothing
 * here follows a link or runs anything.
 *
 * Forkbook's own JSON in another version isn't read at all ([refusal]): the caller says why, and offers the template.
 *
 * Who wrote pasted JSON can't be known, so it never brings nutrition numbers (rule 2): they're calculated here, as for
 * any recipe. A recipe the AI template's answer marks ([ForkbookRecipeJson.AI_FIELD], or the older template's
 * [MARKER]) was converted by an AI chat, and is labeled so (rule 14).
 */
@Suppress("TooManyFunctions") // One entry per thing a caller asks of recipe JSON, and the readers behind them.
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

    /**
     * Why Forkbook's own JSON in [text] isn't read: it's from an older template, or from a newer Forkbook. Null when
     * there's none of that in it. It counts for the whole text, so nothing in it is taken while part is left out.
     */
    fun refusal(text: String, maxChars: Int = MAX_CHARS): JsonRefusal? = scan(text, maxChars).refusal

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

    private class Scan(val nodes: List<Node>, val refusal: JsonRefusal?)

    private fun nodes(text: String, maxChars: Int = MAX_CHARS): List<Node> = scan(text, maxChars).nodes

    /** The recipe objects in [text]: inside code fences when there are any, else the JSON among the words. */
    private fun scan(text: String, maxChars: Int): Scan {
        if (text.length > maxChars || text.none { it == '{' }) return Scan(emptyList(), null)
        val blocks = FENCE.findAll(text).map { it.groupValues[1] }.toList().ifEmpty { listOf(text) }
        var refusal: JsonRefusal? = null
        val nodes = blocks.flatMap { block ->
            val root = parse(block) ?: return@flatMap emptyList()
            when (val own = ForkbookRecipeJson.read(root)) {
                is ForkbookRecipeJson.Found.Recipes -> own.nodes.map(::Forkbook)
                // A newer version wins: updating Forkbook is what reads the file.
                ForkbookRecipeJson.Found.Newer -> emptyList<Node>().also { refusal = JsonRefusal.NEWER_VERSION }
                ForkbookRecipeJson.Found.Older -> emptyList<Node>().also { refusal = refusal ?: JsonRefusal.OLDER_TEMPLATE }
                null -> schemaIn(root)
            }
        }
        return Scan(if (refusal == null) nodes.take(MAX_RECIPES) else emptyList(), refusal)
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

    /** Typed `Recipe` objects; an AI chat that left out `@type` still wrote ingredient lists. */
    private fun schemaIn(root: JsonElement): List<Node> = JsonLdRecipe.recipes(root).ifEmpty {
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
