package app.forkbook.core.domain.taste

import app.forkbook.core.domain.PhraseBook
import app.forkbook.core.model.FoodGroup

/** One ingredient as the word lists read it. */
data class FoodLine(
    /** As the recipe names it: "creamy peanut butter". */
    val name: String,
    /** The kinds of food its name says. */
    val groups: Set<FoodGroup>,
    /** The kinds anywhere in the line as written, its notes and "or" included: what "Never use" goes by. */
    val allGroups: Set<FoodGroup>,
    /** What it is rather than what flavors it: these decide the recipe's main protein. */
    val mainGroups: Set<FoodGroup>,
    /** False when a word list doesn't know it, or knows only its label could say what's in it. */
    val known: Boolean,
    val optional: Boolean = false,
    val parts: List<ReadPart> = emptyList(),
)

/** A stretch of a line with one food in it: [words], and the phrases found in them by where they start. */
class ReadPart(val words: List<String>, val found: List<FoundPhrase>, val without: Set<FoodGroup>)

class FoundPhrase(val start: Int, val length: Int, val groups: Set<FoodGroup>)

/** Reads ingredient lines with [FoodWords]: no AI, no network. */
object FoodReader {
    private val PARTS = Regex("[,;/()]|(?<=\\s)(?:or|ou)(?=\\s)", RegexOption.IGNORE_CASE)

    fun read(name: String, original: String = name, optional: Boolean = false): FoodLine {
        val own = parts(name)
        val all = if (original == name) own else own + parts(original)
        val hits = own.flatMap { it.hits }
        return FoodLine(
            name = name,
            groups = own.flatMapTo(LinkedHashSet()) { it.groups },
            allGroups = all.flatMapTo(LinkedHashSet()) { it.groups },
            mainGroups = own.flatMapTo(LinkedHashSet()) { it.main },
            known = hits.isNotEmpty() && hits.none { it.mixed },
            optional = optional,
            parts = all.map { it.part },
        )
    }

    private class Reading(val part: ReadPart, val hits: List<FoodHit>) {
        val groups get() = hits.flatMap { it.groups } - part.without
        val main get() = hits.filterNot { it.minor }.flatMap { it.groups } - part.without
    }

    private fun parts(text: String): List<Reading> = text.split(PARTS).map { PhraseBook.words(it) }.filter { it.isNotEmpty() }.map { words ->
        val hits = mutableListOf<FoodHit>()
        val found = mutableListOf<FoundPhrase>()
        FoodWords.BOOK.scan(words) { phrase, says, start ->
            hits += says
            found += FoundPhrase(start, phrase.count { it == ' ' } + 1, says.flatMapTo(HashSet()) { it.groups })
        }
        val without = HashSet<FoodGroup>()
        FoodWords.FREE_FROM.scan(words) { _, says, _ -> says.forEach { without += it } }
        Reading(ReadPart(words, found, without), hits)
    }
}
