package app.forkbook.core.importer

import app.forkbook.core.model.DraftIngredient
import app.forkbook.core.model.DraftStep
import app.forkbook.core.model.Origin
import app.forkbook.core.model.RecipeDraft
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * Forkbook's own recipe JSON (Phase 8.10), the shape the AI template asks for:
 * `{"format": "forkbook-recipes", "version": 1, "recipes": [...]}`, with plain field names an AI chat gets right and
 * ingredients and steps as lists of sections. Ingredient lines stay as written, with no amount or unit fields: a
 * recipe's own words are never converted (CLAUDE.md rule 13). The format is in `docs/IMPORT_FORMAT.md`.
 *
 * Read loosely, as an AI chat writes it: the envelope can be missing, a section can be a plain line, a number can be
 * a string. Untrusted like any paste: nothing here follows a link.
 */
@Suppress("TooManyFunctions") // One reader per field's shapes, as JsonLdRecipe.
internal object ForkbookRecipeJson {
    const val FORMAT = "forkbook-recipes"
    const val VERSION = 1

    /** Set by the AI template, on the envelope or a recipe: those recipes are labeled AI-converted (rule 14). */
    const val AI_FIELD = "ai_converted"

    /** One recipe object, and whether an AI chat wrote it. */
    class Node(val recipe: JsonObject, val ai: Boolean)

    /** The recipes in [root] when it's in this shape; null when it isn't, so the schema.org reader takes it. */
    fun recipes(root: JsonElement): List<Node>? = when (root) {
        is JsonObject -> when {
            text(root["format"]).equals(FORMAT, ignoreCase = true) -> {
                val ai = flag(root[AI_FIELD])
                (root["recipes"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().filter(::isRecipe).map { Node(it, ai || flag(it[AI_FIELD])) }
            }
            isRecipe(root) -> listOf(Node(root, flag(root[AI_FIELD])))
            else -> null
        }
        is JsonArray -> root.filterIsInstance<JsonObject>().filter(::isRecipe).map { Node(it, flag(it[AI_FIELD])) }.ifEmpty { null }
        else -> null
    }

    /** A recipe in this shape: a name and `ingredients`, and none of schema.org's own fields, which its reader knows. */
    private fun isRecipe(node: JsonObject): Boolean =
        node.containsKey("ingredients") && node.containsKey("name") && SCHEMA_FIELDS.none(node::containsKey)

    /** [node] as JSON of its own, envelope and all, so one picked from a checklist reads back as itself. */
    fun single(node: Node): String = buildJsonObject {
        put("format", FORMAT)
        put("version", VERSION)
        if (node.ai) put(AI_FIELD, true)
        putJsonArray("recipes") { add(node.recipe) }
    }.toString()

    fun draft(node: Node): RecipeDraft {
        val recipe = node.recipe
        val yieldWords = text(recipe["yield"])
        // "4 servings" in `yield` is servings; "24 cookies" isn't, and stays words, with its servings left to say.
        val fromYield = yieldWords?.let { RecipeYield.read(listOf(it)) }
        return RecipeDraft(
            title = text(recipe["name"]),
            description = block(recipe["description"]),
            servings = servings(recipe["servings"]) ?: fromYield?.takeIf { it.second == null }?.first,
            yieldText = fromYield?.second,
            prepMin = minutes(recipe["prep_minutes"]),
            cookMin = minutes(recipe["cook_minutes"]),
            totalMin = minutes(recipe["total_minutes"]),
            cuisine = text(recipe["cuisine"]),
            keywords = words(recipe["tags"]).take(MAX_TAGS),
            categories = words(recipe["course"]).take(MAX_COURSES),
            ingredients = sections(recipe["ingredients"]).map { (section, line) -> DraftIngredient(line, section) },
            steps = sections(recipe["steps"]).map { (section, line) -> DraftStep(line, section) },
            notes = block(recipe["notes"]),
            imageUrl = link(recipe["image"]),
            author = name(recipe["author"]),
            siteName = name(recipe["source_name"]),
            sourceUrl = link(recipe["source_url"]),
            videoUrl = raw(recipe["video"])?.takeIf { it.trim().startsWith("http", ignoreCase = true) }?.let(VideoLinks::normalize),
            origin = if (node.ai) Origin.AI_CONVERTED else null,
        )
    }

    /**
     * The picture to read first: `image_file`, a file in the zip, then `image`. Its link, if any, is the draft's
     * [RecipeDraft.imageUrl], fetched when a file's picture can't be had.
     */
    fun image(node: Node): JsonImage? = listOf("image_file", "image").firstNotNullOfOrNull { JsonImage.of(raw(node.recipe[it])) }

    /** `image_pdf_page`: the page of the PDF the recipes came from with its picture, counted from the file's first page. */
    fun pdfPage(node: Node): Int? = number(node.recipe["image_pdf_page"])?.takeIf { it >= 1 && it <= MAX_PAGE }?.toInt()

    /** Lines in sections: `[{"section": "Dough", "items": ["300 g flour"]}]`, a plain line, or a list of either. */
    private fun sections(element: JsonElement?, section: String? = null): List<Pair<String?, String>> = when (element) {
        null, JsonNull -> emptyList()
        is JsonArray -> element.flatMap { sections(it, section) }
        is JsonPrimitive -> listOfNotNull(text(element)).map { section to it }
        is JsonObject -> {
            val items = element["items"] ?: element["lines"] ?: element["steps"] ?: element["ingredients"]
            if (items != null) sections(items, text(element["section"]) ?: text(element["name"]) ?: section) else listOfNotNull(text(element["text"])).map { section to it }
        }
    }

    /** Tags or a course: a list, or words split at commas. */
    private fun words(element: JsonElement?): List<String> = when (element) {
        is JsonArray -> element.mapNotNull(::text)
        is JsonPrimitive -> text(element)?.split(',').orEmpty()
        else -> emptyList()
    }.map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    private fun servings(element: JsonElement?): Double? =
        number(element) ?: text(element)?.let { RecipeYield.read(listOf(it)).first }?.takeIf { it > 0 }

    /** Whole minutes: 90, "90", or an ISO duration an AI chat wrote out of habit ("PT1H30M"). */
    private fun minutes(element: JsonElement?): Int? =
        number(element)?.let { Math.round(it).toInt() }?.takeIf { it in 1..MAX_MINUTES } ?: IsoDuration.minutes(text(element))

    private fun number(element: JsonElement?): Double? {
        val primitive = element as? JsonPrimitive ?: return null
        return (primitive.doubleOrNull ?: primitive.contentOrNull?.trim()?.replace(',', '.')?.toDoubleOrNull())?.takeIf { it > 0 && it.isFinite() }
    }

    private fun flag(element: JsonElement?): Boolean = (element as? JsonPrimitive)?.let { it.booleanOrNull ?: (it.doubleOrNull == 1.0) } == true

    /** A person or a site: a name, or an object with one. */
    private fun name(element: JsonElement?): String? = if (element is JsonObject) text(element["name"]) else text(element)

    /** Only `https://` and `http://` links are kept. */
    private fun link(element: JsonElement?): String? = (JsonImage.of(raw(element)) as? JsonImage.Web)?.url

    private fun raw(element: JsonElement?): String? = (element as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun text(element: JsonElement?): String? = JsonLdRecipe.text(element)

    /** A field that can run over several lines, kept as them. */
    private fun block(element: JsonElement?): String? =
        raw(element)?.let(TextCleaner::paragraphs)?.joinToString("\n")?.takeIf { it.isNotEmpty() }

    /** schema.org's own: an object with them is schema.org `Recipe` JSON, whatever else it has. */
    private val SCHEMA_FIELDS = listOf("@type", "@context", "recipeIngredient", "recipeInstructions")
    private const val MAX_TAGS = 8
    private const val MAX_COURSES = 3
    private const val MAX_MINUTES = 7 * 24 * 60
    private const val MAX_PAGE = 100_000.0
}
