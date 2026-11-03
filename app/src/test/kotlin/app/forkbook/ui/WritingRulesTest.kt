package app.forkbook.ui

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * CLAUDE.md rule 14 and planning/DESIGN.md §16, checked on every string in both languages so a new one can't slip
 * past review: no exclamation marks, no medical claims, and one term per concept.
 */
class WritingRulesTest {

    /** Text of every <string> and plural <item>, by "file: name". */
    private fun strings(): Map<String, String> {
        // Unit tests run in the module folder.
        val folders = listOf("src/main/res/values", "src/main/res/values-pt-rBR")
        val parser = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        return folders.flatMap { folder ->
            File(folder).listFiles { f -> f.name.startsWith("strings") && f.name.endsWith(".xml") }.orEmpty().flatMap { file ->
                val doc = parser.parse(file)
                listOf("string", "item").flatMap { tag ->
                    val nodes = doc.getElementsByTagName(tag)
                    (0 until nodes.length).map { i ->
                        val node = nodes.item(i)
                        val name = node.attributes.getNamedItem("name")?.nodeValue ?: node.parentNode.attributes.getNamedItem("name")?.nodeValue
                        "$folder/${file.name}: $name" to node.textContent
                    }
                }
            }
        }.toMap()
    }

    /** The legal texts are English only and keep their precise words. */
    private fun appStrings() = strings().filterKeys { "/strings_legal.xml:" !in it }

    @Test fun stringsWereFound() {
        assertWithMessage("strings read").that(strings().size).isGreaterThan(500)
    }

    @Test fun noExclamationMarks() {
        val found = strings().filterValues { it.contains('!') }
        assertWithMessage("strings with \"!\"").that(found.keys).isEmpty()
    }

    @Test fun noMedicalClaims() {
        val words = Regex(
            "\\b(treat|treats|treating|cure|cures|diagnos\\w*|prescri\\w*|medical-grade|clinically|tratar|trata|curar|cura|diagnostic\\w*|prescrev\\w*|clinicamente)\\b",
            RegexOption.IGNORE_CASE,
        )
        // The disclaimer says what Forkbook doesn't do ("doesn't diagnose, treat, cure…").
        val found = strings().filterValues { words.containsMatchIn(it) }.filterKeys { !it.endsWith(": terms_not_body") }
        assertWithMessage("strings with medical claims").that(found.keys).isEmpty()
    }

    @Test fun plainWordsForAiLimitsAndServices() {
        val jargon = Regex("\\b(quota|cota|AI profiles?|perfis de IA|perfil de IA|AI providers?|provedor(es)? de IA)\\b", RegexOption.IGNORE_CASE)
        val found = appStrings().filterValues { jargon.containsMatchIn(it) }
        assertWithMessage("strings with \"quota\", \"AI profile\" or \"AI provider\"").that(found.keys).isEmpty()
    }

    /** The "Never say" column of planning/DESIGN.md §16. */
    @Test fun oneTermPerConcept() {
        val never = Regex("\\b(dish|dishes|portion|portions|instructions?|inbox|queue|tokens?|prato|pratos)\\b", RegexOption.IGNORE_CASE)
        // AI prices are quoted per million tokens, so Usage under Advanced may say so (as Forkcast's does); never for a key.
        val pricedInTokens = setOf("ai_usage_summary", "ai_price_input", "ai_price_output")
        // "token" is only ever GitHub's (the term list): on Settings › Updates and wherever the text names GitHub's token.
        val token = Regex("\\btokens?\\b", RegexOption.IGNORE_CASE)
        val gitHubs = Regex("GitHub token|token do GitHub")
        fun allowsToken(key: String, text: String) = key.substringAfter(": ").startsWith("update_") || gitHubs.containsMatchIn(text)
        val found = appStrings()
            .filterKeys { key -> key.substringAfter(": ") !in pricedInTokens }
            .filter { (key, text) -> never.containsMatchIn(if (allowsToken(key, text)) token.replace(text, "") else text) }
        assertWithMessage("strings with a word planning/DESIGN.md §16 replaces").that(found.keys).isEmpty()
    }

    /** No food or recipe is called good or bad (CLAUDE.md rule 14), and going over a target isn't failure. */
    @Test fun noJudgingFood() {
        val judging = Regex("\\b(healthy|unhealthy|junk food|cheat meal|guilt\\w*|saudável|saudáveis|besteira)\\b", RegexOption.IGNORE_CASE)
        val found = appStrings().filterValues { judging.containsMatchIn(it) }
        assertWithMessage("strings judging food").that(found.keys).isEmpty()
    }
}
