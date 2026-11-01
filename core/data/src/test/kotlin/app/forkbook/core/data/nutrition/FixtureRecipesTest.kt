package app.forkbook.core.data.nutrition

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.TestDb
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.Recipe
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * Phase 2 acceptance (planning/ROADMAP.md): for 20 hand-checked recipes, calculated kcal per serving is within
 * ±5 % of a manual calculation from the same USDA foods. The manual numbers come from
 * tools/fooddb/check_fixture_recipes.py, which reads the raw USDA files and shares no code with the app.
 */
@RunWith(AndroidJUnit4::class)
class FixtureRecipesTest {
    private val t = TestDb()

    @After fun close() = t.close()

    @Serializable
    private data class FixtureLine(val text: String, val fdcId: Long?, val grams: Double, val kcalPer100g: Double?)

    @Serializable
    private data class Fixture(val title: String, val servings: Double, val expectedKcalPerServing: Double, val lines: List<FixtureLine>)

    private val fixtures: List<Fixture> by lazy {
        val text = javaClass.classLoader!!.getResource("nutrition/fixture_recipes.json")!!.readText()
        Json.decodeFromString(text)
    }

    @Test fun twentyRecipes() {
        assertThat(fixtures).hasSize(20)
    }

    @Test fun kcalPerServingWithinFivePercent(): Unit = runBlocking {
        val report = fixtures.mapIndexed { i, f ->
            val saved = t.repository.save(
                Recipe(id = "f$i", title = f.title, servings = f.servings, ingredients = f.lines.mapIndexed { j, l -> Ingredient("f$i-$j", l.text) }),
            )
            val result = t.nutrition.calculate(saved, t.nutrition.foodsFor(saved))
            val kcal = result[NutrientKey.ENERGY_KCAL].amount
            val off = kcal?.let { (it - f.expectedKcalPerServing) / f.expectedKcalPerServing }
            val ok = off != null && abs(off) <= 0.05 && result.status == NutritionStatus.CALCULATED
            val got = kcal?.let { "%.1f".format(it) }
            val diff = off?.let { "%+.1f%%".format(it * 100) }
            Triple(f, ok, "%-36s expected %6.1f got %6s (%s) %s".format(f.title, f.expectedKcalPerServing, got, diff, result.status)) to
                if (ok) "" else lineDetail(f, saved)
        }
        println(report.joinToString("\n") { it.first.third })
        val failures = report.filter { !it.first.second }.joinToString("\n") { "${it.first.third}\n${it.second}" }
        assertThat(failures).isEmpty()
    }

    private suspend fun lineDetail(f: Fixture, saved: Recipe): String {
        val foods = t.nutrition.foodsFor(saved)
        return f.lines.zip(saved.ingredients).joinToString("\n") { (want, got) ->
            val food = got.foodId?.let { foods[it] }
            "    ${want.text}: want ${want.fdcId} ${"%.1f".format(want.grams)} g; got ${food?.sourceId} ${food?.name?.take(40)} ${got.grams?.let { "%.1f".format(it) }} g ${got.matchStatus}"
        }
    }
}
