package app.forkbook.core.domain.groups

import app.forkbook.core.domain.PhraseBook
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

/** What each phrase says about a recipe's groups. */
internal class GroupDictionary(entries: List<Entry>) : PhraseBook<Hit>(entries.map { it.phrases to it.hits }) {
    companion object {
        fun words(text: String): List<String> = PhraseBook.words(text)

        fun plurals(word: String): Set<String> = PhraseBook.plurals(word)
    }
}
