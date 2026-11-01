package app.forkbook.core.domain.ingredient

import app.forkbook.core.model.MeasureUnit
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.abs

/**
 * Every line in `ingredient/lines.tsv` (400+ lines in real recipes' styles) must parse as the table says.
 * All mismatches are reported together, so one run shows the whole picture.
 */
class IngredientLineParserTest {

    private data class Case(
        val line: String,
        val quantity: Double?,
        val quantityMax: Double?,
        val unit: MeasureUnit?,
        val size: String?,
        val name: String,
        val grams: Double?,
        val ml: Double?,
        val flags: List<String>,
    )

    private val cases: List<Case> by lazy {
        val text = javaClass.classLoader!!.getResource("ingredient/lines.tsv")!!.readText()
        text.lines().filter { it.isNotBlank() && !it.startsWith("#") }.map { row ->
            val c = row.split('\t')
            require(c.size == 9) { "Bad row (${c.size} columns): $row" }
            fun num(s: String) = if (s == "-") null else s.toDouble()
            fun str(s: String) = if (s == "-") null else s
            Case(
                line = c[0],
                quantity = num(c[1]),
                quantityMax = num(c[2]),
                unit = str(c[3])?.let(MeasureUnit::valueOf),
                size = str(c[4]),
                name = c[5],
                grams = num(c[6]),
                ml = num(c[7]),
                flags = str(c[8])?.split(',') ?: emptyList(),
            )
        }
    }

    @Test fun tableHasEnoughCases() {
        assertThat(cases.size).isAtLeast(300)
    }

    @Test fun everyLineParsesAsTheTableSays() {
        val failures = cases.mapNotNull { case -> check(case)?.let { "${case.line}\n    $it" } }
        assertThat(failures.joinToString("\n")).isEmpty()
    }

    private fun check(case: Case): String? {
        val p = IngredientLineParser.parse(case.line)
        val problems = buildList {
            if (!close(p.quantity, case.quantity)) add("quantity ${p.quantity} ≠ ${case.quantity}")
            if (!close(p.quantityMax, case.quantityMax)) add("max ${p.quantityMax} ≠ ${case.quantityMax}")
            if (p.unit != case.unit) add("unit ${p.unit} ≠ ${case.unit}")
            if (p.size != case.size) add("size ${p.size} ≠ ${case.size}")
            if (p.name != case.name) add("name '${p.name}' ≠ '${case.name}'")
            if (!close(p.statedGrams, case.grams, 0.5)) add("grams ${p.statedGrams} ≠ ${case.grams}")
            if (!close(p.statedMl, case.ml, 0.5)) add("ml ${p.statedMl} ≠ ${case.ml}")
            if (p.notCounted != ("nc" in case.flags)) add("notCounted ${p.notCounted}")
            if (p.isOptional != ("opt" in case.flags)) add("optional ${p.isOptional}")
            val alt = case.flags.firstOrNull { it.startsWith("alt:") }?.removePrefix("alt:")
            if (alt != null && p.alternative != alt) add("alternative '${p.alternative}' ≠ '$alt'")
            val prep = case.flags.firstOrNull { it.startsWith("prep:") }?.removePrefix("prep:")
            if (prep != null && p.preparation?.startsWith(prep) != true) add("preparation '${p.preparation}' ≠ '$prep'")
        }
        return problems.takeIf { it.isNotEmpty() }?.joinToString("; ")
    }

    private fun close(a: Double?, b: Double?, tolerance: Double = 0.001) =
        if (a == null || b == null) a == b else abs(a - b) <= tolerance

    // ---- A few behaviours worth naming on their own

    @Test fun originalWordsAreKeptForTheUnit() {
        assertThat(IngredientLineParser.parse("1 Tbsp. butter").unitRaw).isEqualTo("Tbsp.")
    }

    @Test fun countedQuantityIsTheMiddleOfARange() {
        assertThat(IngredientLineParser.parse("2-3 cloves garlic").countedQuantity).isEqualTo(2.5)
        assertThat(IngredientLineParser.parse("2 cloves garlic").countedQuantity).isEqualTo(2.0)
    }

    @Test fun preparationCollectsLeadingWordsAndTheTail() {
        val p = IngredientLineParser.parse("1 cup finely chopped onion, divided")
        assertThat(p.preparation).isEqualTo("finely chopped, divided")
    }

    @Test fun emptyAndOddInputsDontCrash() {
        listOf("", " ", "()", "1", "1/0 cup flour", "½", "- ", "▢", "2 x", "(optional)", "1 (", "or", ",,,").forEach {
            IngredientLineParser.parse(it)
        }
    }
}
