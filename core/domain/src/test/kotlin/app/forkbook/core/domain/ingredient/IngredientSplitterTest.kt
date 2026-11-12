package app.forkbook.core.domain.ingredient

import app.forkbook.core.model.Aisle
import app.forkbook.core.model.BuyItem
import app.forkbook.core.model.MeasureUnit
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.abs

/**
 * Every line in `ingredient/splits.tsv`, in English and Portuguese, must split into the parts the table says (recipe
 * format 2, Phase 8.17). All mismatches are reported together, so one run shows the whole picture.
 */
class IngredientSplitterTest {

    private data class Case(
        val line: String,
        val quantity: Double?,
        val quantityMax: Double?,
        val unit: MeasureUnit?,
        val canonical: String,
        val preparation: String?,
        val note: String?,
        val alternatives: List<String>,
        val aisle: Aisle?,
        val buy: BuyItem?,
        val flags: List<String>,
    )

    private val cases: List<Case> by lazy {
        val text = javaClass.classLoader!!.getResource("ingredient/splits.tsv")!!.readText()
        text.lines().filter { it.isNotBlank() && !it.startsWith("#") }.map { row ->
            val c = row.split('\t')
            require(c.size == 11) { "Bad row (${c.size} columns): $row" }
            fun str(s: String) = if (s == "-") null else s
            fun num(s: String) = str(s)?.toDouble()
            Case(
                line = c[0],
                quantity = num(c[1]),
                quantityMax = num(c[2]),
                unit = str(c[3])?.let(MeasureUnit::valueOf),
                canonical = c[4],
                preparation = str(c[5]),
                note = str(c[6]),
                alternatives = str(c[7])?.split(';') ?: emptyList(),
                aisle = str(c[8])?.let(Aisle::valueOf),
                buy = str(c[9])?.split(':')?.let { (name, quantity, estimate) -> BuyItem(name, num(quantity), estimate = estimate == "y") },
                flags = str(c[10])?.split(',') ?: emptyList(),
            )
        }
    }

    @Test fun tableCoversBothLanguages() {
        assertThat(cases.size).isAtLeast(70)
        assertThat(cases.count { it.line.contains(" de ") }).isAtLeast(20)
    }

    @Test fun everyLineSplitsAsTheTableSays() {
        val failures = cases.mapNotNull { case -> check(case)?.let { "${case.line}\n    $it" } }
        assertThat(failures.joinToString("\n")).isEmpty()
    }

    private fun check(case: Case): String? {
        val s = IngredientSplitter.split(case.line)
        val problems = buildList {
            if (!close(s.quantity, case.quantity)) add("quantity ${s.quantity} ≠ ${case.quantity}")
            if (!close(s.quantityMax, case.quantityMax)) add("max ${s.quantityMax} ≠ ${case.quantityMax}")
            if (s.unit != case.unit) add("unit ${s.unit} ≠ ${case.unit}")
            if (s.canonicalName != case.canonical) add("name '${s.canonicalName}' ≠ '${case.canonical}'")
            if (s.preparation != case.preparation) add("preparation '${s.preparation}' ≠ '${case.preparation}'")
            if (s.note != case.note) add("note '${s.note}' ≠ '${case.note}'")
            if (s.alternatives != case.alternatives) add("alternatives ${s.alternatives} ≠ ${case.alternatives}")
            if (s.aisle != case.aisle) add("aisle ${s.aisle} ≠ ${case.aisle}")
            if (s.buy != case.buy) add("buy ${s.buy} ≠ ${case.buy}")
            if (s.isOptional != ("opt" in case.flags)) add("optional ${s.isOptional}")
            if (s.toTaste != ("taste" in case.flags)) add("toTaste ${s.toTaste}")
            if (s.notCounted != ("nc" in case.flags)) add("notCounted ${s.notCounted}")
            if (s.ambiguous != ("amb" in case.flags)) add("ambiguous ${s.ambiguous} (${s.confidence})")
        }
        return problems.takeIf { it.isNotEmpty() }?.joinToString("; ")
    }

    private fun close(a: Double?, b: Double?) = if (a == null || b == null) a == b else abs(a - b) <= 0.001

    // ---- A few behaviours worth naming on their own

    @Test fun theLineItselfIsNeverPartOfTheResult() {
        // Rule 13: what was written stays with the caller; the parts are beside it, never instead of it.
        val s = IngredientSplitter.split("3 Tablespoons EVOO")
        assertThat(s.name).isEqualTo("EVOO")
        assertThat(s.unitRaw).isEqualTo("Tablespoons")
        assertThat(s.canonicalName).isEqualTo("extra virgin olive oil")
    }

    @Test fun threeWaysToWriteATablespoonAreOneUnit() {
        val units = listOf("3 Tablespoons olive oil", "3 Tbsp olive oil", "3 tbsp. olive oil", "3 colheres (sopa) de azeite").map { IngredientSplitter.split(it).unit }
        assertThat(units.toSet()).containsExactly(MeasureUnit.TABLESPOON)
    }

    @Test fun aCanonicalNameIsItsOwnCanonicalName() {
        cases.forEach { case ->
            val once = IngredientSplitter.split(case.line).canonicalName
            assertThat(IngredientNames.canonical(once)).isEqualTo(once)
        }
    }

    @Test fun aRangeBuysForItsUpperEnd() {
        assertThat(BuyRules.of("lemon juice", 1.0, 2.0, null)).isEqualTo(BuyItem("lemon", 2.0))
        // 2 tbsp of juice a lemon: 3–4 tbsp is 2 lemons, an estimate.
        assertThat(BuyRules.of("lemon juice", 3.0, 4.0, MeasureUnit.TABLESPOON)).isEqualTo(BuyItem("lemon", 2.0, estimate = true))
    }

    @Test fun whatIsBoughtAsItselfHasNothingToBuy() {
        listOf("garlic", "olive oil", "orange", "lemon", "egg", "apple juice").forEach {
            assertThat(BuyRules.of(it, 1.0, null, null)).isNull()
        }
        // Egg whites from a carton are bought as that.
        assertThat(BuyRules.of("egg white", 1.0, null, MeasureUnit.CUP)).isNull()
    }

    @Test fun emptyAndOddInputsDontCrash() {
        listOf("", " ", "()", "1", "½", "- ", "▢", "(optional)", "1 (", "or", ",,,", "(((", "a gosto", "ou").forEach {
            val s = IngredientSplitter.split(it)
            assertThat(s.confidence).isAtMost(1.0)
        }
        assertThat(IngredientSplitter.split("").ambiguous).isTrue()
    }
}
