package app.forkbook.core.importer

import app.forkbook.core.domain.ingredient.IngredientSplitter
import app.forkbook.core.model.BuyItem
import app.forkbook.core.model.DraftIngredient
import app.forkbook.core.model.DraftStep
import app.forkbook.core.model.FormatProblem
import app.forkbook.core.model.FormatProblemKind
import app.forkbook.core.model.IngredientParts
import app.forkbook.core.model.MeasureUnit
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
import kotlin.math.roundToInt

/**
 * Forkbook's own recipe JSON, the shape the AI template asks for (`docs/IMPORT_FORMAT.md`):
 * `{"format": "forkbook-recipes", "version": 2, "recipes": [...]}`. Version 2 is recipe format 2 (Phase 8.17): each
 * ingredient is an object with its line as written (`text`, never converted: CLAUDE.md rule 13) and its parts beside
 * it (amount, unit, canonical name, preparation, note, alternatives, aisle, what to buy), and a step can carry a timer.
 *
 * Read loosely, as an AI chat writes it: a section can be a plain list, an ingredient a plain line (the rules split
 * it), a number a string. What doesn't follow the format is never dropped: the line is kept, the part that failed is
 * left to the rules, and the draft says so in [RecipeDraft.formatProblems], which sends it to review. Nutrition is
 * never read from here (rule 2). Untrusted like any paste: nothing here follows a link.
 */
@Suppress("TooManyFunctions", "LargeClass") // One reader per field's shapes, as JsonLdRecipe.
internal object ForkbookRecipeJson {
    const val FORMAT = "forkbook-recipes"
    const val VERSION = 2

    /** Set by the AI template, on the envelope or a recipe: those recipes are labeled AI-converted (rule 14). */
    const val AI_FIELD = "ai_converted"

    /** One recipe object, and whether an AI chat wrote it. */
    class Node(val recipe: JsonObject, val ai: Boolean)

    /** What JSON in this shape holds. */
    sealed interface Found {
        class Recipes(val nodes: List<Node>) : Found

        /** Forkbook's JSON from before version 2: an older AI template's answer. It isn't read. */
        data object Older : Found

        /** A version this Forkbook doesn't know yet. */
        data object Newer : Found
    }

    /** What [root] holds when it's in this shape; null when it isn't, so the schema.org reader takes it. */
    fun read(root: JsonElement): Found? = when (root) {
        is JsonObject -> when {
            text(root["format"]).equals(FORMAT, ignoreCase = true) -> {
                val ai = flag(root[AI_FIELD])
                versioned(number(root["version"])) {
                    (root["recipes"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().filter(::isRecipe).map { Node(it, ai || flag(it[AI_FIELD])) }
                }
            }
            isRecipe(root) -> loose(listOf(root))
            else -> null
        }
        is JsonArray -> root.filterIsInstance<JsonObject>().filter(::isRecipe).takeIf { it.isNotEmpty() }?.let(::loose)
        else -> null
    }

    private fun versioned(version: Double?, nodes: () -> List<Node>): Found = when {
        version == null || version < VERSION -> Found.Older
        version > VERSION -> Found.Newer
        else -> Found.Recipes(nodes())
    }

    /**
     * Recipes with no envelope around them. Format 2's own field, or a version on a recipe, says they're current;
     * without either they're what the older template asked for.
     */
    private fun loose(recipes: List<JsonObject>): Found {
        val versions = recipes.mapNotNull { number(it["version"]) }
        val current = recipes.any { it.containsKey(INGREDIENT_SECTIONS) }
        return when {
            versions.any { it > VERSION } -> Found.Newer
            current || versions.any { it >= VERSION } -> Found.Recipes(recipes.map { Node(it, flag(it[AI_FIELD])) })
            else -> Found.Older
        }
    }

    /** A recipe in this shape: a name and ingredients, and none of schema.org's own fields, which its reader knows. */
    private fun isRecipe(node: JsonObject): Boolean =
        node.containsKey("name") && (node.containsKey(INGREDIENT_SECTIONS) || node.containsKey("ingredients")) && SCHEMA_FIELDS.none(node::containsKey)

    /** [node] as JSON of its own, envelope and all, so one picked from a checklist reads back as itself. */
    fun single(node: Node): String = buildJsonObject {
        put("format", FORMAT)
        put("version", VERSION)
        if (node.ai) put(AI_FIELD, true)
        putJsonArray("recipes") { add(node.recipe) }
    }.toString()

    fun draft(node: Node): RecipeDraft {
        val recipe = node.recipe
        val problems = mutableListOf<FormatProblem>()
        val made = yieldOf(recipe["yield"])
        val source = recipe["source"]
        return RecipeDraft(
            title = text(recipe["name"]),
            description = block(recipe["description"]),
            // "yield": {"amount": 4, "label": "servings"} is servings; 24 cookies isn't, and its servings are left to say.
            servings = servings(recipe["servings"]) ?: made.servings,
            yieldText = made.words,
            yieldAmount = made.amount,
            yieldLabel = made.label,
            unitSystem = text(recipe["unit_system"])?.let(RecipeFormat::unitSystem),
            prepMin = minutes(recipe["prep_minutes"]),
            cookMin = minutes(recipe["cook_minutes"]),
            totalMin = minutes(recipe["total_minutes"]),
            cuisine = text(recipe["cuisine"]),
            keywords = words(recipe["tags"]).take(MAX_TAGS),
            categories = words(recipe["course"]).take(MAX_COURSES),
            ingredients = ingredients(recipe[INGREDIENT_SECTIONS] ?: recipe["ingredients"], null, problems),
            steps = steps(recipe[STEP_SECTIONS] ?: recipe["steps"], null, problems),
            notes = block(recipe["notes"]),
            imageUrl = link(recipe["image"]),
            author = name(recipe["author"]) ?: (source as? JsonObject)?.let { name(it["author"]) },
            siteName = name(recipe["source_name"]) ?: sourceName(source),
            sourceUrl = link(recipe["source_url"]) ?: sourceLink(source),
            videoUrl = raw(recipe["video"])?.takeIf { it.trim().startsWith("http", ignoreCase = true) }?.let(VideoLinks::normalize),
            origin = if (node.ai) Origin.AI_CONVERTED else null,
            formatProblems = problems.take(MAX_PROBLEMS),
        )
    }

    /**
     * The picture to read first: `image_file`, a file in the zip, then `image`. Its link, if any, is the draft's
     * [RecipeDraft.imageUrl], fetched when a file's picture can't be had.
     */
    fun image(node: Node): JsonImage? = listOf("image_file", "image").firstNotNullOfOrNull { JsonImage.of(raw(node.recipe[it])) }

    /** `image_pdf_page`: the page of the PDF the recipes came from with its picture, counted from the file's first page. */
    fun pdfPage(node: Node): Int? = number(node.recipe["image_pdf_page"])?.takeIf { it >= 1 && it <= MAX_PAGE }?.toInt()

    // ---- Ingredients

    /**
     * Ingredients in sections: `[{"title": "For the sauce", "items": [{"text": "2 tbsp butter", …}]}]`. A plain list,
     * and a plain line in place of an object, read too.
     */
    private fun ingredients(element: JsonElement?, section: String?, problems: MutableList<FormatProblem>): List<DraftIngredient> = when (element) {
        null, JsonNull -> emptyList()
        is JsonArray -> element.flatMap { ingredients(it, section, problems) }
        is JsonPrimitive -> listOfNotNull(text(element)).map { DraftIngredient(it, section) }
        is JsonObject -> {
            val items = element["items"] ?: element["ingredients"] ?: element["lines"]
            if (items != null) ingredients(items, title(element) ?: section, problems) else listOfNotNull(ingredient(element, section, problems))
        }
    }

    /** One ingredient object. Its line is what `text` says; without one, the line is put together from its parts and review says so. */
    private fun ingredient(item: JsonObject, section: String?, problems: MutableList<FormatProblem>): DraftIngredient? {
        val written = text(item["text"])
        val line = written ?: builtLine(item)
        if (line == null) {
            problems += FormatProblem(FormatProblemKind.UNREADABLE, value = item.toString().take(MAX_SHOWN))
            return null
        }
        if (written == null) problems += FormatProblem(FormatProblemKind.TEXT_MISSING, line)
        val (low, high) = amount(item["quantity"], line, problems)
        val given = IngredientParts(
            quantity = low,
            quantityMax = high,
            unit = unit(item["unit"], line, problems),
            name = text(item["name"])?.lowercase(),
            preparation = text(item["preparation"]),
            note = text(item["note"]),
            optional = flag(item["optional"]),
            toTaste = flag(item["to_taste"]),
            alternatives = words(item["alternatives"]),
            aisle = text(item["aisle"])?.let { word -> RecipeFormat.aisle(word) ?: null.also { problems += FormatProblem(FormatProblemKind.AISLE, line, word) } },
            buy = buy(item["buy"], line, problems),
        )
        return DraftIngredient(line, section, parts = IngredientSplitter.complete(line, given))
    }

    /** A line for an ingredient that came without its `text`: "3 clove garlic". Null when it has no name either. */
    private fun builtLine(item: JsonObject): String? {
        val name = text(item["name"]) ?: return null
        val quantity = when (val q = item["quantity"]) {
            is JsonObject -> listOfNotNull(number(q["min"]), number(q["max"])).joinToString("–") { plain(it) }.ifEmpty { null }
            else -> number(q)?.let(::plain)
        }
        return listOfNotNull(quantity, text(item["unit"]), name).joinToString(" ")
    }

    /** A number, or `{"min": 3, "max": 4}`. One that can't be an amount is left to the line's own words. */
    private fun amount(element: JsonElement?, line: String, problems: MutableList<FormatProblem>): Pair<Double?, Double?> {
        fun bad() = (null to null).also { problems += FormatProblem(FormatProblemKind.QUANTITY, line, shown(element)) }
        return when (element) {
            null, JsonNull -> null to null
            is JsonObject -> {
                val min = number(element["min"])
                val max = number(element["max"])
                when {
                    min == null || max == null || min > max -> bad()
                    min == max -> min to null
                    else -> min to max
                }
            }
            else -> number(element)?.let { it to null } ?: bad()
        }
    }

    private fun unit(element: JsonElement?, line: String, problems: MutableList<FormatProblem>): MeasureUnit? {
        val word = text(element) ?: return null
        return RecipeFormat.unit(word) ?: null.also { problems += FormatProblem(FormatProblemKind.UNIT, line, word) }
    }

    /** `{"name": "lemon", "quantity": 2, "estimate": true}`: what to buy when it isn't the ingredient. It needs a name. */
    private fun buy(element: JsonElement?, line: String, problems: MutableList<FormatProblem>): BuyItem? {
        if (element == null || element is JsonNull) return null
        val item = element as? JsonObject
        val name = item?.let { text(it["name"]) }
        if (item == null || name == null) {
            problems += FormatProblem(FormatProblemKind.BUY, line, shown(element))
            return null
        }
        val quantity = item["quantity"]?.takeIf { it !is JsonNull }?.let { q ->
            number(q) ?: null.also { problems += FormatProblem(FormatProblemKind.QUANTITY, line, shown(q)) }
        }
        return BuyItem(name.lowercase(), quantity, unit(item["unit"], line, problems), flag(item["estimate"]))
    }

    // ---- Steps

    /** Steps in sections, one per item: `{"text": "Simmer.", "timer_minutes": 20}`, or a plain line. */
    private fun steps(element: JsonElement?, section: String?, problems: MutableList<FormatProblem>): List<DraftStep> = when (element) {
        null, JsonNull -> emptyList()
        is JsonArray -> element.flatMap { steps(it, section, problems) }
        is JsonPrimitive -> listOfNotNull(text(element)).map { DraftStep(it, section) }
        is JsonObject -> {
            val items = element["items"] ?: element["steps"] ?: element["lines"]
            val words = text(element["text"])
            when {
                items != null -> steps(items, title(element) ?: section, problems)
                words != null -> listOf(DraftStep(words, section, timerSeconds = timer(element["timer_minutes"])))
                else -> emptyList<DraftStep>().also { problems += FormatProblem(FormatProblemKind.UNREADABLE, value = element.toString().take(MAX_SHOWN)) }
            }
        }
    }

    /** Minutes, which can have a fraction ("0.5" is 30 seconds). Anything else is no timer. */
    private fun timer(element: JsonElement?): Int? =
        number(element)?.takeIf { it <= MAX_MINUTES }?.let { (it * SECONDS_PER_MINUTE).roundToInt() }?.takeIf { it > 0 }

    // ---- Smaller fields

    private class Yield(val servings: Double? = null, val words: String? = null, val amount: Double? = null, val label: String? = null)

    /**
     * `{"amount": 24, "label": "cookies"}`, or words as before ("24 cookies", "Serves 4"). Servings said as a yield are
     * servings; anything else stays what it makes, in parts and in words.
     */
    private fun yieldOf(element: JsonElement?): Yield {
        if (element is JsonObject) {
            val amount = number(element["amount"])
            val label = text(element["label"])
            val words = listOfNotNull(amount?.let(::plain), label).joinToString(" ").ifEmpty { null } ?: return Yield()
            val asWords = RecipeYield.read(listOf(words))
            return if (asWords.second == null && amount != null) Yield(servings = amount) else Yield(words = words, amount = amount, label = label)
        }
        val words = text(element) ?: return Yield()
        val (number, rest) = RecipeYield.read(listOf(words))
        return if (rest == null) Yield(servings = number) else Yield(words = rest)
    }

    /** `source`: where it's from, as an object with `name` and `url`, a link, or a name. */
    private fun sourceName(source: JsonElement?): String? = when (source) {
        is JsonObject -> name(source["name"])
        else -> text(source)?.takeIf { link(source) == null }
    }

    private fun sourceLink(source: JsonElement?): String? = if (source is JsonObject) link(source["url"]) else link(source)

    /** A section's heading: `title` in format 2; `section` and `name` as the older template and chats write it. */
    private fun title(section: JsonObject): String? = text(section["title"]) ?: text(section["section"]) ?: text(section["name"])

    /** Tags, a course or alternatives: a list, or words split at commas. */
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

    /** A number above zero, also when written as a string ("1.5", "1,5"). */
    private fun number(element: JsonElement?): Double? {
        val primitive = element as? JsonPrimitive ?: return null
        return (primitive.doubleOrNull ?: primitive.contentOrNull?.trim()?.replace(',', '.')?.toDoubleOrNull())?.takeIf { it > 0 && it.isFinite() }
    }

    /** 3 for 3.0, 1.5 for 1.5: a number in a line put together here, never a recipe's own words. */
    private fun plain(value: Double): String = if (value == Math.rint(value)) value.toLong().toString() else value.toString()

    private fun shown(element: JsonElement?): String = (text(element) ?: element.toString()).take(MAX_SHOWN)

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
    private const val INGREDIENT_SECTIONS = "ingredient_sections"
    private const val STEP_SECTIONS = "step_sections"
    private const val MAX_TAGS = 8
    private const val MAX_COURSES = 3
    private const val MAX_MINUTES = 7 * 24 * 60
    private const val MAX_PAGE = 100_000.0
    private const val SECONDS_PER_MINUTE = 60

    /** A recipe's review lists this many at most; a file that wrong is read again from a better answer. */
    private const val MAX_PROBLEMS = 40
    private const val MAX_SHOWN = 80
}
