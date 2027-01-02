package app.forkbook.core.domain

import app.forkbook.core.domain.ask.AskWords

/**
 * Phrases looked up by their words, folded (lowercase, no accents), longest first at each position. A phrase's last
 * word is also found in its plural forms, in English and Portuguese ("taco" finds "tacos", "pão" finds "pães",
 * "pastel" finds "pastéis"); a word inside a phrase is written as it's said.
 */
internal open class PhraseBook<T>(entries: List<Pair<List<String>, List<T>>>) {
    private val hits: Map<String, List<T>>
    private val starts: Set<String>
    val longest: Int

    init {
        val map = HashMap<String, MutableList<T>>()
        entries.forEach { (phrases, says) ->
            phrases.forEach { phrase ->
                val words = words(phrase)
                require(words.isNotEmpty()) { "Empty phrase" }
                plurals(words.last()).forEach { last ->
                    val key = (words.dropLast(1) + last).joinToString(" ")
                    val list = map.getOrPut(key) { mutableListOf() }
                    says.forEach { hit -> if (hit !in list) list += hit }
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
    fun scan(tokens: List<String>, onFind: (phrase: String, hits: List<T>, start: Int) -> Unit) {
        val seen = HashSet<String>()
        var i = 0
        while (i < tokens.size) {
            val found = longestAt(tokens, i)
            if (found != null && seen.add(found.first)) onFind(found.first, found.second, i)
            i += found?.third ?: 1
        }
    }

    /** The longest phrase starting at [i]: its key, hits and length in words. */
    private fun longestAt(tokens: List<String>, i: Int): Triple<String, List<T>, Int>? {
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
