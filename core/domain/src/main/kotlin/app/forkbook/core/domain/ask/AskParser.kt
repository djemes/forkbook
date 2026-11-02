package app.forkbook.core.domain.ask

import app.forkbook.core.domain.UnitConversions
import app.forkbook.core.model.MealTargets

/** What a part of a request asks for. Each one shows as a chip the user can take out. */
enum class AskPartKind { KCAL_MAX, PROTEIN_MIN, CARBS_MAX, FAT_MAX, TIME_MAX, CUISINE, MEAL, WITHOUT, SIMILAR }

/**
 * One understood part of a request, at [range] in its text. [amount] is in kcal, grams or minutes (CLAUDE.md rule 13);
 * [words] is what the user typed, for a cuisine, meal, "without" or "similar to".
 */
data class AskPart(val kind: AskPartKind, val range: IntRange, val amount: Double? = null, val words: String? = null)

/** Words to look for in the recipes' text, any one of them, as prefixes. [soft] ones rank recipes, never hide them. */
data class AskTerm(val words: List<String>, val soft: Boolean = false)

/** A request, read by rules (DSC-2): no AI, no network. */
data class AskRequest(
    val terms: List<AskTerm> = emptyList(),
    /** Recipes that mention any of these are left out ("without nuts"). */
    val without: List<AskTerm> = emptyList(),
    val maxMinutes: Int? = null,
    val targets: MealTargets = MealTargets(),
    /** "similar to my lasagna": the title words. */
    val similarTo: String? = null,
    val parts: List<AskPart> = emptyList(),
) {
    /** The terms a recipe must match at least one of. */
    val matchTerms: List<AskTerm> get() = terms.filterNot { it.soft }
    val isEmpty: Boolean get() = terms.isEmpty() && without.isEmpty() && parts.isEmpty()
}

/**
 * Reads what the Ask bar holds (DSC-1, planning/ARCHITECTURE.md §7): calories, protein, carbs and fat per serving, time,
 * cuisine, meal, "without" and "similar to", in English and Portuguese. What's left becomes words to search for.
 */
object AskParser {
    // Explicit edges: \b counts only ASCII letters as word characters, and "até" ends in one that isn't.
    private const val START = "(?<![\\p{L}\\p{N}])"
    private const val END = "(?![\\p{L}\\p{N}])"
    private const val NUM = "(\\d{1,3}(?:[.,]\\d{3})+|\\d+(?:[.,]\\d+)?)"
    private const val GRAMS = "\\s*(?:g|grams?|gramas?)?\\s*(?:of\\s+|de\\s+)?"
    private const val AT_MOST = "(?:(?:under|below|less than|fewer than|max|maximum|up to|at most|no more than|around|about|" +
        "até|abaixo de|menos de|no máximo|máximo|cerca de)\\s+|[<≤]\\s*)?"
    private const val AT_LEAST = "(?:(?:at least|min|minimum|over|more than|above|pelo menos|no mínimo|mínimo|mais de|acima de)\\s+|[>≥]\\s*)?"

    private fun rx(pattern: String) = Regex("$START(?:$pattern)$END", RegexOption.IGNORE_CASE)

    private val SIMILAR = rx(
        "(?:similar to|something like|parecid[oa] com|semelhante ao?|no estilo d[oea])\\s+(?:my\\s+|the\\s+|meu\\s+|minha\\s+|o\\s+|a\\s+)?([^,;.]+)",
    )
    private val ENERGY = rx(
        AT_MOST + NUM + "\\s*-?\\s*(kcal|kilocalories?|calories?|cals?|calorias?|kj|kilojoules?|quilojoules?)" +
            "(?:\\s+(?:per|a|each|por)\\s+(?:serving|portion|porção|pessoa|person))?",
    )
    private val PROTEIN = rx(AT_LEAST + NUM + GRAMS + "(?:protein|proteína|proteina)s?")
    private val CARBS = rx(AT_MOST + NUM + GRAMS + "(?:carbs?|carbohydrates?|carboidratos?)")
    private val FAT = rx(AT_MOST + NUM + GRAMS + "(?:fat|gordura)s?")
    private val TIME = rx("(?:(?:under|in|less than|within|max|up to|at most|até|em|menos de|no máximo)\\s+)?" + NUM + "\\s*-?\\s*(min(?:ute)?s?|minutos?|h|hrs?|hours?|horas?)")

    private val HIGH_PROTEIN = rx("high[- ]protein|protein[- ]rich|rich in protein|lots of protein|ric[oa] em proteínas?|muita proteína|proteic[oa]")
    private val LOW_CARB = rx("low[- ]carbs?|low[- ]carbohydrate|fewer carbs|less carbs|baixo carboidrato|pouco carboidrato|low carb")
    private val LOW_FAT = rx("low[- ]fat|pouca gordura|baixa gordura|baixo teor de gordura")
    private val LIGHT = rx("low[- ]cal(?:orie)?s?|low in calories|lighter|light|leve|poucas calorias|baixa caloria|baixas calorias")
    private val QUICK = rx("quick|quickly|fast|speedy|rápid[oa]|rapidinh[oa]")
    private val WITHOUT = rx("(?:without|sem)\\s+(\\p{L}[\\p{L}'-]*)|(\\p{L}+)-free")
    private val TOKEN = Regex("[\\p{L}\\p{N}]+")
    private val JOINER = Regex("[\\s-]*")

    /** The defaults behind words with no number, until Settings › Meal targets makes them the user's (Phase 7). */
    const val HIGH_PROTEIN_G = 30.0
    const val LOW_CARB_G = 30.0
    const val LOW_FAT_G = 15.0
    const val LIGHT_KCAL = 500.0
    const val QUICK_MINUTES = 30

    private const val MAX_TERMS = 8
    private val KCAL_RANGE = 50.0..5000.0
    private val GRAMS_RANGE = 1.0..500.0
    private val MINUTES_RANGE = 1..24 * 60
    private const val MINUTES_PER_HOUR = 60

    fun parse(text: String): AskRequest = Reader(text).read()

    /** The text with [part] taken out, tidied: no doubled spaces or stray commas. */
    fun remove(text: String, part: AskPart): String {
        if (part.range.last >= text.length) return text
        return text.removeRange(part.range)
            .replace(Regex("\\s*([,;])\\s*(?=[,;]|$)"), "")
            .replace(Regex("^\\s*[,;]\\s*"), "")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
    }

    /** "1,200" and "1.200" are twelve hundred; "1,5" is one and a half. */
    internal fun number(text: String): Double? {
        val grouped = Regex("\\d{1,3}(?:[.,]\\d{3})+").matches(text)
        return if (grouped) text.replace(Regex("[.,]"), "").toDoubleOrNull() else text.replace(',', '.').toDoubleOrNull()
    }

    /** Plain words, each a term of its own: for "similar to …" when no recipe has that title. */
    fun wordTerms(text: String): List<AskTerm> = TOKEN.findAll(text).map { AskWords.fold(it.value) }
        .filter { it.length > 1 && it !in AskWords.STOP && !it.all(Char::isDigit) }
        .distinct()
        .map { AskTerm(listOf(AskWords.stem(it))) }
        .toList()

    @Suppress("TooManyFunctions") // One reader per kind of part.
    private class Reader(val text: String) {
        val taken = BooleanArray(text.length)
        val parts = mutableListOf<AskPart>()
        var targets = MealTargets()
        var minutes: Int? = null
        var similar: String? = null
        val terms = mutableListOf<AskTerm>()
        val without = mutableListOf<AskTerm>()

        fun read(): AskRequest {
            SIMILAR.findAll(text).forEach { m ->
                val words = m.groupValues[1].trim()
                if (words.isNotEmpty() && similar == null && claim(m.range)) {
                    similar = words
                    parts += AskPart(AskPartKind.SIMILAR, m.range, words = words)
                }
            }
            numbers()
            defaults()
            WITHOUT.findAll(text).forEach { m ->
                val word = (m.groups[1] ?: m.groups[2])?.value ?: return@forEach
                if (claim(m.range)) {
                    without += AskTerm(listOf(AskWords.stem(AskWords.fold(word))))
                    parts += AskPart(AskPartKind.WITHOUT, m.range, words = word)
                }
            }
            words()
            return AskRequest(terms.take(MAX_TERMS), without, minutes, targets, similar, parts.sortedBy { it.range.first })
        }

        private fun numbers() {
            ENERGY.findAll(text).forEach { m ->
                val n = number(m.groupValues[1]) ?: return@forEach
                val kcal = if (m.groupValues[2].lowercase().let { it == "kj" || it.contains("joule") }) UnitConversions.kjToKcal(n) else n
                if (kcal in KCAL_RANGE) set(AskPartKind.KCAL_MAX, m.range, kcal)
            }
            amounts(PROTEIN, AskPartKind.PROTEIN_MIN)
            amounts(CARBS, AskPartKind.CARBS_MAX)
            amounts(FAT, AskPartKind.FAT_MAX)
            TIME.findAll(text).forEach { m ->
                val n = number(m.groupValues[1]) ?: return@forEach
                val unit = m.groupValues[2].lowercase()
                val total = if (unit.startsWith("h")) n * MINUTES_PER_HOUR else n
                if (total.toInt() in MINUTES_RANGE) set(AskPartKind.TIME_MAX, m.range, total)
            }
        }

        private fun amounts(regex: Regex, kind: AskPartKind) = regex.findAll(text).forEach { m ->
            val n = number(m.groupValues[1]) ?: return@forEach
            if (n in GRAMS_RANGE) set(kind, m.range, n)
        }

        private fun defaults() {
            phrase(HIGH_PROTEIN, AskPartKind.PROTEIN_MIN, HIGH_PROTEIN_G)
            phrase(LOW_CARB, AskPartKind.CARBS_MAX, LOW_CARB_G)
            phrase(LOW_FAT, AskPartKind.FAT_MAX, LOW_FAT_G)
            phrase(LIGHT, AskPartKind.KCAL_MAX, LIGHT_KCAL)
            phrase(QUICK, AskPartKind.TIME_MAX, QUICK_MINUTES.toDouble())
        }

        private fun phrase(regex: Regex, kind: AskPartKind, amount: Double) = regex.findAll(text).forEach { set(kind, it.range, amount) }

        /** The first amount of a kind counts; a second one is read, so its words aren't searched, and dropped. */
        private fun set(kind: AskPartKind, range: IntRange, amount: Double) {
            if (!claim(range)) return
            if (parts.any { it.kind == kind }) return
            parts += AskPart(kind, range, amount)
            when (kind) {
                AskPartKind.KCAL_MAX -> targets = targets.copy(kcalMax = amount)
                AskPartKind.PROTEIN_MIN -> targets = targets.copy(proteinMinG = amount)
                AskPartKind.CARBS_MAX -> targets = targets.copy(carbsMaxG = amount)
                AskPartKind.FAT_MAX -> targets = targets.copy(fatMaxG = amount)
                AskPartKind.TIME_MAX -> minutes = amount.toInt()
                else -> Unit
            }
        }

        /** Cuisine and meal phrases first, longest first; what's left is searched as words. */
        private fun words() {
            val tokens = TOKEN.findAll(text).filter { m -> m.range.none { taken[it] } }.toList()
            var i = 0
            while (i < tokens.size) {
                val used = phraseAt(tokens, i)
                if (used > 0) {
                    i += used
                    continue
                }
                val word = AskWords.fold(tokens[i].value)
                val searchable = word.length > 1 && word !in AskWords.STOP && !word.all(Char::isDigit)
                if (searchable) {
                    val term = AskTerm(listOf(AskWords.stem(word)))
                    if (term !in terms) terms += term
                }
                i++
            }
        }

        /** How many tokens from [start] make a cuisine or meal, or 0. */
        private fun phraseAt(tokens: List<MatchResult>, start: Int): Int {
            for (n in minOf(AskWords.LONGEST, tokens.size - start) downTo 1) {
                val run = tokens.subList(start, start + n)
                val adjacent = run.zipWithNext().all { (a, b) -> JOINER.matches(text.substring(a.range.last + 1, b.range.first)) }
                if (!adjacent) continue
                val phrase = run.joinToString(" ") { AskWords.fold(it.value) }
                val (kind, id) = AskWords.PHRASES[phrase] ?: continue
                val range = run.first().range.first..run.last().range.last
                val typed = text.substring(range.first, range.last + 1)
                if (kind == AskWords.Kind.CUISINE) {
                    val term = AskTerm(AskWords.cuisineWords(id))
                    if (term !in terms) {
                        terms += term
                        parts += AskPart(AskPartKind.CUISINE, range, words = typed)
                    }
                } else {
                    val term = AskTerm(AskWords.MEALS.getValue(id), soft = true)
                    if (term !in terms) {
                        terms += term
                        parts += AskPart(AskPartKind.MEAL, range, words = typed)
                    }
                }
                return n
            }
            return 0
        }

        private fun claim(range: IntRange): Boolean {
            if (range.any { taken[it] }) return false
            range.forEach { taken[it] = true }
            return true
        }
    }
}
