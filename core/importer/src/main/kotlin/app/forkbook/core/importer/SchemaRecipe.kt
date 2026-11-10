package app.forkbook.core.importer

import app.forkbook.core.model.DraftIngredient
import app.forkbook.core.model.DraftStep
import app.forkbook.core.model.RecipeDraft
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

/** A source's own course or category: a few at most, as course tags (LIB-12). */
private const val MAX_CATEGORIES = 3

/**
 * Reads schema.org `Recipe` data (IMP-3): JSON-LD first, then microdata. This is the path that covers most recipe sites
 * with no AI. Page text is untrusted: nothing here follows a link or runs anything (planning/ARCHITECTURE.md §5).
 */
internal object SchemaRecipe {
    fun read(document: Document): RecipeDraft? = JsonLdRecipe.read(document) ?: MicrodataRecipe.read(document)
}

/** Sites write JSON-LD loosely, so every field takes the shapes seen in the wild: a value, a list, or an object around either. */
@Suppress("TooManyFunctions") // One reader per field's shapes: steps, ingredient groups, keywords, pictures, names.
internal object JsonLdRecipe {

    val json = Json {
        isLenient = true
        ignoreUnknownKeys = true
        allowTrailingComma = true
    }

    /** The recipe a page is about: with several, the one with the most ingredients. */
    fun read(document: Document): RecipeDraft? {
        val nodes = document.select("script[type*=ld+json]").flatMap { script ->
            val text = script.data().trim().removePrefix("<!--").removeSuffix("-->").trim().removeSuffix(";")
            val root = runCatching { json.parseToJsonElement(text) }.getOrNull() ?: return@flatMap emptyList()
            recipes(root)
        }
        return nodes.maxByOrNull { list(it["recipeIngredient"] ?: it["ingredients"]).size }?.let(::draft)
    }

    /** Every `Recipe` object under [element]: in a list, a `@graph`, or a page's main entity. */
    fun recipes(element: JsonElement): List<JsonObject> = when (element) {
        is JsonArray -> element.flatMap(::recipes)
        is JsonObject -> if (isRecipe(element)) {
            listOf(element)
        } else {
            NESTED.flatMap { key -> element[key]?.let(::recipes).orEmpty() }
        }
        else -> emptyList()
    }

    private fun isRecipe(node: JsonObject): Boolean =
        list(node["@type"]).any { (it as? JsonPrimitive)?.contentOrNull?.substringAfterLast('/')?.substringAfterLast(':').equals("Recipe", ignoreCase = true) }

    fun draft(node: JsonObject): RecipeDraft {
        val (servings, yieldText) = RecipeYield.read(list(node["recipeYield"] ?: node["yield"]).mapNotNull(::text))
        return RecipeDraft(
            title = text(node["name"]) ?: text(node["headline"]),
            description = text(node["description"]),
            servings = servings,
            yieldText = yieldText,
            prepMin = IsoDuration.minutes(text(node["prepTime"])),
            cookMin = IsoDuration.minutes(text(node["cookTime"])),
            totalMin = IsoDuration.minutes(text(node["totalTime"])),
            cuisine = list(node["recipeCuisine"]).firstNotNullOfOrNull(::text),
            keywords = keywords(node["keywords"]),
            categories = keywords(node["recipeCategory"]).take(MAX_CATEGORIES),
            ingredients = ingredients(node["recipeIngredient"] ?: node["ingredients"], null),
            steps = steps(node["recipeInstructions"], null),
            imageUrl = image(node["image"]),
            videoUrl = PageVideo.fromJson(node["video"]),
            author = list(node["author"]).firstNotNullOfOrNull(::name),
            siteName = list(node["publisher"]).firstNotNullOfOrNull(::name),
            statedNutritionJson = StatedNutrition.read(fields(node["nutrition"])),
        )
    }

    private fun steps(element: JsonElement?, section: String?): List<DraftStep> = when (element) {
        null, JsonNull -> emptyList()
        is JsonArray -> element.flatMap { steps(it, section) }
        is JsonPrimitive -> TextCleaner.paragraphs(element.contentOrNull.orEmpty()).map { DraftStep(it, section) }
        is JsonObject -> {
            val items = element["itemListElement"]
            when {
                items != null -> steps(items, text(element["name"]) ?: section)
                else -> listOfNotNull(text(element["text"]) ?: text(element["name"]) ?: text(element["description"])).map { DraftStep(it, section) }
            }
        }
    }

    /**
     * Ingredient lines, each a string as schema.org has them, or in groups the way steps have sections: a `HowToSection`
     * with a `name` and its lines in `itemListElement` (Phase 8.8). An item written as an object gives its text.
     */
    private fun ingredients(element: JsonElement?, group: String?): List<DraftIngredient> = when (element) {
        null, JsonNull -> emptyList()
        is JsonArray -> element.flatMap { ingredients(it, group) }
        is JsonPrimitive -> listOfNotNull(text(element)).map { DraftIngredient(it, group) }
        is JsonObject -> {
            val items = element["itemListElement"] ?: element["recipeIngredient"]
            if (items != null) {
                ingredients(items, text(element["name"]) ?: group)
            } else {
                listOfNotNull(text(element["text"]) ?: text(element["name"]) ?: text(element["description"])).map { DraftIngredient(it, group) }
            }
        }
    }

    private fun keywords(element: JsonElement?): List<String> =
        list(element).mapNotNull(::text).flatMap { it.split(',') }.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(MAX_KEYWORDS)

    private fun image(element: JsonElement?): String? = list(element).firstNotNullOfOrNull { item ->
        when (item) {
            is JsonObject -> text(item["url"]) ?: text(item["contentUrl"])
            else -> text(item)
        }
    }

    private fun name(element: JsonElement): String? = if (element is JsonObject) text(element["name"]) else text(element)

    private fun fields(element: JsonElement?): Map<String, String> =
        list(element).filterIsInstance<JsonObject>().firstOrNull()?.mapNotNull { (k, v) -> text(v)?.let { k to it } }?.toMap().orEmpty()

    private fun list(element: JsonElement?): List<JsonElement> = when (element) {
        null, JsonNull -> emptyList()
        is JsonArray -> element.toList()
        else -> listOf(element)
    }

    fun text(element: JsonElement?): String? = when (element) {
        is JsonPrimitive -> element.contentOrNull?.let(TextCleaner::line)?.takeIf { it.isNotEmpty() }
        is JsonObject -> text(element["@value"])
        else -> null
    }

    private val NESTED = listOf("@graph", "mainEntity", "mainEntityOfPage", "itemReviewed", "about")
    private const val MAX_KEYWORDS = 8
}

private object MicrodataRecipe {

    fun read(document: Document): RecipeDraft? {
        val scopes = document.select("[itemscope][itemtype~=(?i)schema\\.org/Recipe/?$]")
        val root = scopes.maxByOrNull { it.select("[itemprop=recipeIngredient], [itemprop=ingredients]").size } ?: return null
        fun value(name: String) = root.selectFirst("[itemprop=$name]")?.let(::itemValue)
        fun values(name: String) = root.select("[itemprop=$name]").mapNotNull(::itemValue)
        val instructions = root.select("[itemprop=recipeInstructions]")
        val (servings, yieldText) = RecipeYield.read(values("recipeYield"))
        return RecipeDraft(
            title = value("name"),
            description = value("description"),
            servings = servings,
            yieldText = yieldText,
            prepMin = IsoDuration.minutes(value("prepTime")),
            cookMin = IsoDuration.minutes(value("cookTime")),
            totalMin = IsoDuration.minutes(value("totalTime")),
            cuisine = value("recipeCuisine"),
            categories = values("recipeCategory").flatMap { it.split(',') }.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(MAX_CATEGORIES),
            ingredients = (values("recipeIngredient") + values("ingredients")).map(::DraftIngredient),
            steps = instructions.flatMap(::stepsFrom),
            imageUrl = imageOf(root.selectFirst("[itemprop=image]")),
            author = root.selectFirst("[itemprop=author]")?.let(::itemValue),
        )
    }

    private fun imageOf(element: Element?): String? {
        val image: Element = element ?: return null
        return listOf("abs:src", "abs:content", "content").map { image.attr(it) }.firstOrNull { it.isNotEmpty() }
    }

    /** One step per list item or paragraph inside; otherwise the element's text. */
    private fun stepsFrom(element: Element): List<DraftStep> {
        val parts = element.select("li, p").map { TextCleaner.line(it.text()) }.filter { it.isNotEmpty() }
        return (parts.ifEmpty { listOfNotNull(itemValue(element)) }).map { DraftStep(it) }
    }

    private fun itemValue(element: Element): String? {
        val raw = element.attr("content").ifEmpty { element.attr("datetime") }.ifEmpty { element.text() }
        return TextCleaner.line(raw).takeIf { it.isNotEmpty() }
    }
}
