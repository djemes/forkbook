package app.forkbook.core.importer

import app.forkbook.core.model.NutrientKey
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.jsoup.Jsoup
import org.jsoup.parser.Parser

/** Text from a page, as a person would read it: no tags or entities, single spaces. */
internal object TextCleaner {

    private val SPACES = Regex("""[\s   ]+""")
    private val BLOCKS = Regex("""(?i)<\s*(?:br|/p|/li|/div|/h\d)\s*/?\s*>""")
    private val MARKUP = Regex("""[<&]""")

    /** One line. Sites double-escape, so entities are decoded until they stop changing. */
    fun line(raw: String): String {
        var text = raw
        repeat(2) { if (MARKUP.containsMatchIn(text)) text = Parser.unescapeEntities(Jsoup.parse(text).text(), false) }
        return SPACES.replace(text, " ").trim()
    }

    /** A block of text as its paragraphs: by HTML breaks and new lines. */
    fun paragraphs(raw: String): List<String> =
        BLOCKS.replace(raw, "\n").split('\n').map(::line).filter { it.isNotEmpty() }
}

/** ISO 8601 durations, the way recipe sites write them: "PT1H30M", "P0DT0H45M", "PT90M", and the odd "PT1.5H". */
internal object IsoDuration {

    private val PATTERN = Regex("""^P(?:(\d+(?:\.\d+)?)D)?(?:T(?:(\d+(?:\.\d+)?)H)?(?:(\d+(?:\.\d+)?)M)?(?:(\d+(?:\.\d+)?)S)?)?$""", RegexOption.IGNORE_CASE)

    /** Whole minutes, or null when it's absent, unreadable or zero (sites write "PT0M" for "not given"). */
    fun minutes(text: String?): Int? {
        val m = PATTERN.find(text?.trim().orEmpty()) ?: return null
        fun part(i: Int) = m.groupValues[i].toDoubleOrNull() ?: 0.0
        val total = part(1) * MINUTES_PER_DAY + part(2) * MINUTES_PER_HOUR + part(3) + part(4) / SECONDS_PER_MINUTE
        return Math.round(total).toInt().takeIf { it > 0 }
    }

    private const val MINUTES_PER_DAY = 1440
    private const val MINUTES_PER_HOUR = 60
    private const val SECONDS_PER_MINUTE = 60
}

/** `recipeYield`: "4", "4 servings", "Serves 4-6", "Makes 24 cookies", or a list of those. */
internal object RecipeYield {

    private val NUMBER = Regex("""\d+(?:[.,]\d+)?""")
    private val SERVING_WORDS = Regex("""(?i)\b(?:serves?|servings?|people|persons?|portions?|porç(?:ão|ões)|pessoas?|personnes?)\b""")
    private val LEAD = Regex("""(?i)^(?:serves?|makes?|yields?|rendimento|rende)\s*:?\s*""")

    /** Servings, and the words when they say more than that ("24 cookies"). */
    fun read(values: List<String>): Pair<Double?, String?> {
        val cleaned = values.map(TextCleaner::line).filter { it.isNotEmpty() }
        val number = cleaned.firstNotNullOfOrNull { NUMBER.find(it)?.value?.replace(',', '.')?.toDoubleOrNull() }?.takeIf { it > 0 }
        val words = cleaned.firstOrNull { it.any(Char::isLetter) && !SERVING_WORDS.containsMatchIn(it) }
        return number to words?.let { LEAD.replace(it, "") }
    }
}

/** The source's own nutrition, per serving (`recipe.statedNutritionJson`, NUT-5). Kept apart from calculated numbers. */
internal object StatedNutrition {

    private val FIELDS = mapOf(
        "calories" to NutrientKey.ENERGY_KCAL,
        "proteinContent" to NutrientKey.PROTEIN_G,
        "carbohydrateContent" to NutrientKey.CARBS_G,
        "fatContent" to NutrientKey.FAT_G,
        "saturatedFatContent" to NutrientKey.SAT_FAT_G,
        "transFatContent" to NutrientKey.TRANS_FAT_G,
        "unsaturatedFatContent" to NutrientKey.MONO_FAT_G,
        "cholesterolContent" to NutrientKey.CHOLESTEROL_MG,
        "fiberContent" to NutrientKey.FIBER_G,
        "sugarContent" to NutrientKey.SUGARS_G,
        "sodiumContent" to NutrientKey.SODIUM_MG,
    )
    private val AMOUNT = Regex("""\d+(?:[.,]\d+)?""")

    /** Null when nothing could be read. A value in mg where grams are expected ("cholesterol 30 g") is the site's own. */
    fun read(fields: Map<String, String>): String? {
        val values = fields.mapNotNull { (name, text) ->
            val key = FIELDS[name] ?: return@mapNotNull null
            val amount = AMOUNT.find(text)?.value?.replace(',', '.')?.toDoubleOrNull() ?: return@mapNotNull null
            key.name to JsonPrimitive(amount)
        }.toMap()
        return if (values.isEmpty()) null else JsonObject(values).toString()
    }
}
