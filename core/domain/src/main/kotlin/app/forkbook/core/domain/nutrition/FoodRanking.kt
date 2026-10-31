package app.forkbook.core.domain.nutrition

import app.forkbook.core.domain.ingredient.IngredientNames

/**
 * Orders search results for an ingredient name, so "onion" picks "Onions, raw" and not "Onion rings,
 * breaded" (NUT-3). Pure rules on USDA's naming style ("Food, variety, state"); no AI.
 */
object FoodRanking {

    data class Candidate(val id: String, val name: String, val dataType: String?, val hasEnergy: Boolean)

    data class Ranked(val candidate: Candidate, val score: Double, val confidence: Double)

    private val COOKING = setOf(
        "cooked", "boiled", "roasted", "fried", "baked", "grilled", "steamed", "broiled", "braised", "stewed", "sauteed",
        "microwaved", "toasted", "canned", "dried", "dehydrated", "frozen", "smoked", "pickled", "prepared", "drained",
        "heated", "scrambled", "poached", "candied", "sweetened", "salted", "unprepared", "reconstituted", "cured",
    )

    /** Words that mark a processed product or a different kind of entry. */
    private val PENALIZED = setOf(
        "babyfood", "fast", "restaurant", "candies", "candy", "snacks", "snack", "cereals", "soup", "beverage",
        "beverages", "imitation", "industrial", "mix", "flavored", "substitute", "formula", "toddler", "infant",
        "frosting", "pie", "cake", "cookie", "cookies", "sandwich", "dressing", "spread", "nfs", "ns", "sauce",
    )

    /** Words USDA adds that say little ("all commercial varieties", "includes …"). */
    private val NEUTRAL = setOf(
        "raw", "fresh", "all", "type", "types", "variety", "varieties", "commercial", "and", "or", "with", "without",
        "includes", "include", "regular", "plain", "whole", "mature", "seeds", "year", "round", "average", "usda",
        "food", "distribution", "program", "for", "of", "the", "in", "from", "made", "s", "meat", "only", "added",
        "enriched", "unenriched", "broilers", "fryers", "broiler", "fresh", "separable", "lean", "fat", "trimmed",
        "grade", "grades", "choice", "select", "a", "d", "vitamin", "fluid", "red", "ripe",
    )

    private val DATA_TYPE_BONUS = mapOf("SR_LEGACY" to 4.0, "FOUNDATION" to 2.0, "FNDDS" to 0.0, "BRANDED" to -2.0)

    fun rank(query: String, candidates: List<Candidate>): List<Ranked> {
        val words = IngredientNames.searchWords(query)
        if (words.isEmpty()) return emptyList()
        val head = words.last()
        val queryCooking = words.filter { it in COOKING }.toSet()
        val scored = candidates.map { it to score(it, words, head, queryCooking) }
        val best = scored.maxOfOrNull { it.second } ?: return emptyList()
        return scored.sortedWith(compareByDescending<Pair<Candidate, Double>> { it.second }.thenBy { it.first.name.length })
            .map { (c, s) -> Ranked(c, s, confidence(s, words.size, best)) }
    }

    private fun score(c: Candidate, words: List<String>, head: String, queryCooking: Set<String>): Double {
        val segments = c.name.lowercase().split(',').map { seg -> tokens(seg) }
        val all = segments.flatten()
        val allSet = all.toSet()
        val first = segments.firstOrNull().orEmpty().toSet()
        var s = 0.0
        val missing = words.count { w -> w !in allSet }
        s -= missing * 30
        s += words.count { it in first } * 3
        if (head in first) s += 20 else if (head in allSet) s += 6
        // Every first-segment word the query didn't ask for makes a different food ("Onion rings").
        s -= first.count { it !in words && it !in NEUTRAL } * 6
        s -= all.count { it !in words && it !in NEUTRAL } * 1.5
        val candidateCooking = allSet.filter { it in COOKING }
        if (queryCooking.isEmpty()) {
            if ("raw" in allSet) s += 6
            s -= candidateCooking.size * 7
        } else {
            s += candidateCooking.count { it in queryCooking } * 6
        }
        s -= allSet.count { it in PENALIZED && it !in words } * 12
        if (c.name.split(Regex("""[\s,]+""")).any(::isBrandWord)) s -= 8
        s += DATA_TYPE_BONUS[c.dataType] ?: 0.0
        if (!c.hasEnergy) s -= 25
        return s
    }

    /** USDA writes brand names in capitals ("CAMPBELL'S"). */
    private fun isBrandWord(word: String): Boolean {
        val letters = word.filter(Char::isLetter)
        return letters.length > 2 && letters.all(Char::isUpperCase)
    }

    private fun tokens(text: String): List<String> =
        text.split(Regex("""[^\p{L}\p{N}%]+""")).filter { it.isNotBlank() }.map(IngredientNames::singular)

    /** 0–1: how sure the top choice is. A full match with the head noun up front scores about 0.9. */
    private fun confidence(score: Double, wordCount: Int, best: Double): Double {
        val ideal = 20.0 + wordCount * 3 + 10
        val absolute = (score / ideal).coerceIn(0.0, 1.0)
        return if (score < best) absolute * 0.8 else absolute
    }
}
