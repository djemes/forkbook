package app.forkbook.core.domain

import java.util.Locale

/** Turns what the user typed into a safe full-text query (LIB-4). */
object SearchQuery {
    private const val MAX_TOKENS = 12
    private val separators = Regex("[^\\p{L}\\p{N}]+")

    /**
     * Words of the search text, lowercased. Only letters and digits survive, so the user can't type FTS
     * syntax (quotes, `-`, `*`, `NEAR`): the operators AND/OR/NOT are case-sensitive and every token is lowercase.
     */
    fun tokens(text: String): List<String> = text
        .lowercase(Locale.ROOT)
        .split(separators)
        .filter { it.isNotEmpty() }
        .distinct()
        .take(MAX_TOKENS)

    /**
     * An FTS4 MATCH expression where every word must appear as a word prefix ("chick" finds "chicken"),
     * or null when there's nothing to search for.
     */
    fun ftsMatch(text: String): String? = tokens(text)
        .takeIf { it.isNotEmpty() }
        ?.joinToString(" ") { "$it*" }

    /**
     * An FTS4 MATCH expression for any one of [words] (DSC-2): each a word prefix, or a phrase ending in one
     * ("middle eastern" → `"middle eastern*"`). Null when nothing is left to search for.
     */
    fun anyOf(words: List<String>): String? = words
        .mapNotNull { w -> tokens(w).takeIf { it.isNotEmpty() }?.let { if (it.size == 1) "${it[0]}*" else "\"${it.joinToString(" ")}*\"" } }
        .distinct()
        .takeIf { it.isNotEmpty() }
        ?.joinToString(" OR ")

    /** Every word of [text] in the title column: finds "my lasagna" by its title. */
    fun inTitle(text: String): String? = tokens(text).takeIf { it.isNotEmpty() }?.joinToString(" ") { "title:$it*" }
}
