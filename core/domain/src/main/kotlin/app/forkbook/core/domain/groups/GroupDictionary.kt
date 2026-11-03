package app.forkbook.core.domain.groups

import app.forkbook.core.domain.ask.AskWords
import app.forkbook.core.model.CuisineGroup
import app.forkbook.core.model.TypeGroup

/** What a phrase says about a recipe: a cuisine, a type or both, each with how much it counts. */
internal data class Hit(val cuisine: CuisineGroup? = null, val type: TypeGroup? = null, val weight: Double)

/** Phrases with what they say. One with no hits only takes its words, so "french toast" isn't French. */
internal class Entry(val phrases: List<String>, val hits: List<Hit>)

internal fun cuisine(group: CuisineGroup, vararg phrases: String, w: Double = 6.0) = Entry(phrases.toList(), listOf(Hit(cuisine = group, weight = w)))

internal fun type(group: TypeGroup, vararg phrases: String, w: Double = 6.0) = Entry(phrases.toList(), listOf(Hit(type = group, weight = w)))

/** A dish: its cuisine and its type, either of them null. */
internal fun dish(cuisine: CuisineGroup?, type: TypeGroup?, vararg phrases: String, cw: Double = 6.0, tw: Double = 6.0) =
    Entry(phrases.toList(), listOfNotNull(cuisine?.let { Hit(cuisine = it, weight = cw) }, type?.let { Hit(type = it, weight = tw) }))

internal fun neutral(vararg phrases: String) = Entry(phrases.toList(), emptyList())

/**
 * Phrases looked up by their words, folded (lowercase, no accents), longest first at each position. A phrase's last
 * word is also found in its plural forms, in English and Portuguese ("taco" finds "tacos", "pão" finds "pães",
 * "pastel" finds "pastéis"); a word inside a phrase is written as it's said.
 */
internal class GroupDictionary(entries: List<Entry>) {
    private val hits: Map<String, List<Hit>>
    private val starts: Set<String>
    val longest: Int

    init {
        val map = HashMap<String, MutableList<Hit>>()
        entries.forEach { entry ->
            entry.phrases.forEach { phrase ->
                val words = words(phrase)
                require(words.isNotEmpty()) { "Empty phrase" }
                plurals(words.last()).forEach { last ->
                    val key = (words.dropLast(1) + last).joinToString(" ")
                    val list = map.getOrPut(key) { mutableListOf() }
                    entry.hits.forEach { hit -> if (hit !in list) list += hit }
                }
            }
        }
        hits = map
        starts = map.keys.mapTo(HashSet()) { it.substringBefore(' ') }
        longest = map.keys.maxOf { it.count { c -> c == ' ' } + 1 }
    }

    /**
     * Every phrase found in [tokens], each once, longest first: "pão de queijo" is one phrase, not "pão" and "queijo".
     * [onFind] gets the phrase as found, its hits and where it starts.
     */
    fun scan(tokens: List<String>, onFind: (phrase: String, hits: List<Hit>, start: Int) -> Unit) {
        val seen = HashSet<String>()
        var i = 0
        while (i < tokens.size) {
            val found = longestAt(tokens, i)
            if (found != null && seen.add(found.first)) onFind(found.first, found.second, i)
            i += found?.third ?: 1
        }
    }

    /** The longest phrase starting at [i]: its key, hits and length in words. */
    private fun longestAt(tokens: List<String>, i: Int): Triple<String, List<Hit>, Int>? {
        if (tokens[i] !in starts) return null
        return (minOf(longest, tokens.size - i) downTo 1).firstNotNullOfOrNull { n ->
            val key = if (n == 1) tokens[i] else tokens.subList(i, i + n).joinToString(" ")
            hits[key]?.let { Triple(key, it, n) }
        }
    }

    companion object {
        private val NOT_WORD = Regex("[^\\p{L}\\p{N}]+")

        /** Text as folded words: "Pão-de-queijo!" → [pao, de, queijo]. */
        fun words(text: String): List<String> = AskWords.fold(text).split(NOT_WORD).filter { it.isNotEmpty() }

        /** A word and its plurals: taco(s), sandwich(es), berry → berries, pão → pães, limão → limões, pastel → pastéis, pudim → pudins. */
        @Suppress("MagicNumber") // Letter counts.
        fun plurals(word: String): Set<String> = buildSet {
            add(word)
            add(word + "s")
            if (ES_ENDINGS.any { word.endsWith(it) }) add(word + "es")
            if (word.length > 2 && word.endsWith("y") && word[word.length - 2] !in "aeiou") add(word.dropLast(1) + "ies")
            if (word.endsWith("ao")) {
                add(word.dropLast(2) + "aes")
                add(word.dropLast(2) + "oes")
            }
            if (word.length > 3 && word.endsWith("l")) add(word.dropLast(1) + "is")
            if (word.endsWith("m")) add(word.dropLast(1) + "ns")
        }

        /** Endings that take "es": sandwich → sandwiches, tomato → tomatoes, flor → flores. */
        private val ES_ENDINGS = listOf("s", "x", "z", "ch", "sh", "o", "r")
    }
}
