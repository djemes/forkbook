package app.forkbook.core.domain.cooking

import app.forkbook.core.domain.ingredient.IngredientLineParser
import app.forkbook.core.domain.ingredient.IngredientNames
import java.text.Normalizer

/**
 * Which ingredients a step mentions (CK-3), matched by name at runtime and never stored. A step usually says
 * less than the list ("add the flour" for "all-purpose flour"), so the food's last word is enough, unless
 * that word means little alone ("soy sauce" and "the sauce"). Among lines sharing a last word, the ones
 * the step names most fully win: "olive oil" over "sesame oil" when the step says "olive oil".
 */
object StepIngredients {

    private val WORDS = Regex("""[\p{L}\p{N}'-]+""")
    private val ACCENTS = Regex("""\p{M}+""")

    /** Too general alone: these need another word of the name beside them. */
    private val WEAK_HEADS = setOf("sauce", "powder", "juice", "zest", "seed", "leaf", "paste", "mix", "extract", "water")

    private class Candidate(val index: Int, val head: String, val score: Int)

    /** Indices of the [lines] (ingredient lines as written) that [step] mentions, in list order. */
    fun matching(step: String, lines: List<String>): List<Int> = matcher(lines)(step)

    /**
     * Reads [lines] once and returns a matcher for any number of steps. A recipe's steps share it: reading every line
     * again for every step kept cooking mode's first frame waiting on a long recipe (8.7).
     */
    fun matcher(lines: List<String>): (String) -> List<Int> {
        val names = lines.map { line -> IngredientNames.searchWords(IngredientLineParser.parse(line).name).map(::fold) }
        return { step ->
            val mentioned = WORDS.findAll(fold(step)).map { IngredientNames.singular(it.value) }.toSet()
            val candidates = names.mapIndexedNotNull { index, words -> candidate(index, words, mentioned) }
            candidates.groupBy { it.head }.values.flatMap { same ->
                val best = same.maxOf { it.score }
                same.filter { it.score == best }
            }.map { it.index }.sorted()
        }
    }

    private fun candidate(index: Int, words: List<String>, mentioned: Set<String>): Candidate? {
        val head = words.lastOrNull() ?: return null
        val score = words.count { it in mentioned }
        val enough = head in mentioned && (head !in WEAK_HEADS || score > 1 || words.size == 1)
        return if (enough) Candidate(index, head, score) else null
    }

    private fun fold(text: String): String = ACCENTS.replace(Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD), "")
}
