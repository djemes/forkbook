package app.forkbook.core.importer

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * Phase 4's acceptance: at least 90 % of pages import a title, ingredients and steps with no AI. The fixtures keep the
 * markup of real recipe sites (tags, classes, itemprops, JSON-LD keys and shapes, entities and escapes), trimmed to
 * what parsing reads, with made-up words and example.com links (`tools/importer-fixtures/scramble_sites.py`).
 * Nothing here touches the network.
 */
class FixtureSitesTest {

    private val folder = File("src/test/resources/sites")

    private val sites: List<Pair<String, String>> = File(folder, "sites.tsv").readLines().filter { it.isNotBlank() }.map {
        val (file, url) = it.split('\t')
        file to url
    }

    private fun read(file: String, url: String) = RecipePage.read(File(folder, file).readText(), url)

    @Test fun moreThanThirtySitesAreCovered() {
        val hosts = sites.map { (_, url) -> java.net.URI(url).host.removePrefix("www.") }.toSet()
        assertThat(hosts.size).isAtLeast(30)
    }

    @Test fun ninetyPercentImportWithNoAi() {
        val failed = sites.filterNot { (file, url) -> read(file, url).draft?.isRecipe == true }.map { it.first }
        val rate = (sites.size - failed.size).toDouble() / sites.size
        assertWithMessage("pages that didn't import: $failed").that(rate).isAtLeast(0.9)
    }

    @Test fun whatImportsLooksRight() {
        for ((file, url) in sites) {
            val draft = read(file, url).draft ?: continue
            assertWithMessage("$file title").that(draft.title.orEmpty()).doesNotContain("&amp;")
            assertWithMessage("$file source").that(draft.sourceUrl).isEqualTo(url)
            for (line in draft.ingredients) {
                assertWithMessage("$file ingredient").that(line.text).doesNotMatch("(?s).*<[a-z/].*")
                assertWithMessage("$file ingredient").that(line.text).isNotEmpty()
            }
            for (step in draft.steps) assertWithMessage("$file step").that(step.text).doesNotMatch("(?s).*</?(p|li|div|span)\\b.*")
        }
    }
}
