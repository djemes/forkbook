package app.forkbook.core.domain.shopping

import app.forkbook.core.domain.ask.AskWords

/**
 * Settings › Cooking › Pantry staples (Phase 8.17): what the owner usually has. A staple matches a food named the same,
 * or the same with words that only say which kind ("black pepper", "kosher salt", "farinha de trigo"), never another
 * food that ends in the word: "bell pepper" isn't pepper, "olive oil" is the owner's to add.
 */
object PantryStaples {

    /** Words before a staple that keep it the same staple (English). */
    private val BEFORE = setOf(
        "black", "white", "ground", "freshly", "fresh", "cracked", "kosher", "sea", "table", "fine", "coarse", "flaky",
        "iodized", "granulated", "caster", "superfine", "white", "all-purpose", "all", "purpose", "plain", "vegetable",
        "neutral", "cooking", "canola", "sunflower", "cold", "warm", "hot", "boiling", "tap", "filtered", "lukewarm",
    )

    /** Words after a staple that keep it the same staple (Portuguese). */
    private val AFTER = setOf(
        "fino", "fina", "grosso", "grossa", "refinado", "refinada", "cristal", "de", "trigo", "cozinha", "do", "reino",
        "moida", "moido", "filtrada", "gelada", "morna", "quente", "fervente", "vegetal", "soja", "girassol", "canola",
        "branca", "branco", "preta", "preto",
    )

    fun matches(staples: Collection<String>, name: String): Boolean {
        val words = words(name)
        if (words.isEmpty()) return false
        return staples.any { staple ->
            val own = words(staple)
            own.isNotEmpty() && words.windowed(own.size).withIndex().any { (at, window) ->
                window == own && words.take(at).all { it in BEFORE } && words.drop(at + own.size).all { it in AFTER }
            }
        }
    }

    private fun words(text: String): List<String> = Aisles.key(text).replace('-', ' ').split(' ').filter { it.isNotBlank() }.map { AskWords.fold(it) }
}
