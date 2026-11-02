package app.forkbook.core.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.LibraryQuery
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.Step
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.time.Duration.Companion.minutes
import kotlin.time.measureTime

/**
 * Phase 1 acceptance: search finds by ingredient in under 100 ms with 1,000 recipes. This runs on the JVM's
 * SQLite under Robolectric, so it guards against regressions (a lost index, a full scan); the phone itself is
 * checked by hand in Phase 8.
 */
@RunWith(AndroidJUnit4::class)
class SearchSpeedTest {
    private val t = TestDb()

    @After fun close() = t.close()

    private val words = listOf(
        "chicken", "beef", "tofu", "rice", "noodles", "garlic", "onion", "tomato", "basil", "cumin",
        "paprika", "lentils", "spinach", "potato", "carrot", "ginger", "lemon", "yogurt", "butter", "flour",
    )

    @Test fun ingredientSearchOverAThousandRecipesIsFast() = runTest(timeout = 5.minutes) {
        repeat(RECIPES) { n ->
            val ingredients = (0 until INGREDIENTS).map { k -> Ingredient("i$n-$k", "${k + 1} cups ${words[(n * 7 + k * 3) % words.size]} $n") }
            t.repository.save(
                Recipe(
                    id = "r$n",
                    title = "Recipe $n ${words[n % words.size]}",
                    notes = "Note $n",
                    ingredients = ingredients + Ingredient("i$n-x", if (n == 777) "1 tsp saffron threads" else "salt"),
                    steps = listOf(Step("s$n", "Cook everything.")),
                ),
            )
        }

        // Warm up, then take the median of several runs.
        repeat(3) { t.library.library(LibraryQuery("saffron")) }
        val times = (1..RUNS).map { measureTime { t.library.library(LibraryQuery("garlic")) } }.sorted()
        val rare = t.library.library(LibraryQuery("saffron"))

        assertThat(rare.map { it.id }).containsExactly("r777")
        assertThat(t.library.library(LibraryQuery("garlic")).size).isGreaterThan(100)
        assertThat(times[RUNS / 2].inWholeMilliseconds).isLessThan(100)

        // The Ask bar (Phase 6): several terms, a time limit and a calorie target, over the same recipes.
        val ask = LibraryQuery("quick garlic and ginger, 650 kcal, Asian")
        repeat(3) { t.library.results(ask) }
        val askTimes = (1..RUNS).map { measureTime { t.library.results(ask) } }.sorted()
        assertThat(askTimes[RUNS / 2].inWholeMilliseconds).isLessThan(100)
    }

    private companion object {
        const val RECIPES = 1_000
        const val INGREDIENTS = 8
        const val RUNS = 15
    }
}
