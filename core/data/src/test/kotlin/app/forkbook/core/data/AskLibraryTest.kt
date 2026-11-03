package app.forkbook.core.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import app.forkbook.core.domain.ask.AskFit
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.LibraryFilters
import app.forkbook.core.model.LibraryQuery
import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.Origin
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.Step
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/** The Ask bar over a real database (DSC-1, DSC-2): full-text search, filters and the ranking together. */
@RunWith(AndroidJUnit4::class)
class AskLibraryTest {
    private val t = TestDb()

    @After fun close() = t.close()

    @Suppress("LongParameterList")
    private suspend fun add(
        id: String,
        title: String,
        ingredients: List<String>,
        kcal: Double? = null,
        protein: Double? = null,
        cuisine: String? = null,
        totalMin: Int? = null,
        origin: Origin = Origin.MANUAL,
        parent: String? = null,
        carbs: Double? = null,
    ) {
        t.repository.save(
            Recipe(
                id = id,
                title = title,
                cuisine = cuisine,
                cookMin = totalMin,
                origin = origin,
                parentRecipeId = parent,
                ingredients = ingredients.mapIndexed { i, text -> Ingredient("$id-$i", text) },
                steps = listOf(Step("$id-s", "Cook.")),
            ),
        )
        // The bundled database's own numbers don't matter here: set the ones each test reads.
        t.db.nutritionDao().setSummary(id, kcal, protein, if (kcal != null) NutritionStatus.CALCULATED else NutritionStatus.UNAVAILABLE)
        t.db.nutritionDao().setCarbsAndFat(id, carbs, null)
    }

    private suspend fun ask(text: String, filters: LibraryFilters = LibraryFilters()) = t.library.results(LibraryQuery(text, filters))

    private suspend fun seed() {
        val teriyaki = listOf("300 g chicken thighs", "rice", "soy sauce")
        add("teriyaki", "Chicken teriyaki bowl", teriyaki, kcal = 548.0, protein = 42.0, cuisine = "Japanese", totalMin = 35, carbs = 60.0)
        val pad = listOf("rice noodles", "200 g chicken breast", "peanuts")
        add("pad", "Pad thai", pad, kcal = 820.0, protein = 38.0, cuisine = "Thai", totalMin = 30, carbs = 32.0)
        add("curry", "Green curry", listOf("chicken", "coconut milk"), kcal = 1600.0, protein = 40.0, cuisine = "Thai", totalMin = 45)
        val lasagna = listOf("lasagna noodles", "ricotta cheese", "ground beef", "tomato sauce")
        add("lasagna", "Lasagna", lasagna, kcal = 900.0, protein = 45.0, cuisine = "Italian", totalMin = 90)
        add("ziti", "Baked ziti", listOf("ziti", "ricotta cheese", "ground beef", "tomato sauce"), kcal = 700.0, protein = 35.0, cuisine = "Italian", totalMin = 60)
        add("cake", "Carrot cake", listOf("flour", "sugar", "carrots", "eggs"), kcal = 450.0, protein = 6.0, totalMin = 80)
        val lighter = listOf("lasagna noodles", "part-skim ricotta", "turkey")
        add("light", "Lighter lasagna", lighter, kcal = 560.0, protein = 41.0, cuisine = "Italian", origin = Origin.AI_ADAPTED, parent = "lasagna")
    }

    @Test fun theRoadmapsExampleFindsLibraryMatchesWithNoAi() = runTest {
        seed()
        val r = ask("650 kcal, chicken, Asian")
        assertThat(r.recipes.map { it.id }).containsExactly("teriyaki", "pad").inOrder()
        assertThat(r.ask!!.fits).containsExactly("pad", AskFit.Portion(0.75))
    }

    @Test fun aRecipeWithALighterVersionSaysSo() = runTest {
        seed()
        val half = ask("lasagna under 650 kcal")
        assertThat(half.recipes.map { it.id }).containsExactly("light", "lasagna").inOrder()
        assertThat(half.ask!!.fits).containsExactly("lasagna", AskFit.Portion(0.5))
        // Half a serving has too little protein; the lighter version has enough.
        val lighter = ask("lasagna, 600 kcal, 40 g protein")
        assertThat(lighter.recipes.map { it.id }).containsExactly("lasagna", "light").inOrder()
        assertThat(lighter.ask!!.fits).containsExactly("lasagna", AskFit.Lighter("light"))
        assertThat(ask("lasagna, 600 kcal, 44 g protein").recipes).isEmpty()
    }

    @Test fun lowCarbAppliesToTheLibrary() = runTest {
        seed()
        // Pad thai's 32 g is under 30 g at ¾ of a serving; the teriyaki bowl's 60 g is over at the serving that fits its calories.
        val r = ask("low carb chicken, 650 kcal")
        assertThat(r.recipes.map { it.id }).containsExactly("pad")
        assertThat(r.ask!!.request.parts.map { it.kind }).contains(app.forkbook.core.domain.ask.AskPartKind.CARBS_MAX)
    }

    @Test fun partialMatchesComeAfterTheFullOnes() = runTest {
        seed()
        val r = ask("chicken peanuts")
        assertThat(r.recipes.first().id).isEqualTo("pad")
        assertThat(r.ask!!.fullMatches).isEqualTo(1)
        assertThat(r.recipes.map { it.id }).containsExactly("pad", "teriyaki", "curry")
    }

    @Test fun timeAndTheFilterSheetBothNarrow() = runTest {
        seed()
        assertThat(ask("quick chicken").recipes.map { it.id }).containsExactly("pad")
        assertThat(ask("chicken", LibraryFilters(maxTotalMin = 40)).recipes.map { it.id }).containsExactly("teriyaki", "pad")
    }

    @Test fun withoutLeavesRecipesOut() = runTest {
        seed()
        assertThat(ask("chicken without peanuts").recipes.map { it.id }).containsExactly("teriyaki", "curry")
    }

    @Test fun similarToFindsRecipesSharingIngredients() = runTest {
        seed()
        val r = ask("similar to my lasagna")
        assertThat(r.recipes.map { it.id }).containsAtLeast("ziti", "light")
        assertThat(r.recipes.map { it.id }).containsNoneOf("lasagna", "cake", "teriyaki")
        // A title the Library doesn't have: its words are searched instead.
        assertThat(ask("similar to coconut").recipes.map { it.id }).containsExactly("curry")
    }

    /** Cuisine and type words find recipes through their groups (LIB-12), not only through their text. */
    @Test fun groupsAnswerCuisineAndTypeWords() = runTest {
        seed()
        add("tiramisu", "Tiramisu", listOf("mascarpone", "ladyfingers", "espresso"))
        add("brigadeiro", "Brigadeiro", listOf("leite condensado", "chocolate em pó"))
        add("risotto", "Mushroom risotto", listOf("arborio rice", "mushrooms", "parmesan"))
        // The risotto never says "Italian": its group does.
        assertThat(ask("italian").recipes.map { it.id }).containsAtLeast("risotto", "lasagna", "tiramisu")
        val r = ask("italian dessert")
        assertThat(r.recipes.first().id).isEqualTo("tiramisu")
        assertThat(r.ask!!.fullMatches).isEqualTo(1)
        // A type narrows: no main course is a dessert.
        assertThat(ask("dessert").recipes.map { it.id }).containsExactly("tiramisu", "brigadeiro", "cake")
        assertThat(ask("sobremesa brasileira").recipes.first().id).isEqualTo("brigadeiro")
        // Dinner only ranks, mains first.
        assertThat(ask("dinner").recipes).hasSize(10)
        assertThat(ask("dinner").recipes.take(6).map { it.id }).containsExactly("teriyaki", "pad", "curry", "lasagna", "light", "risotto")
    }

    @Test fun aPlainWordSearchesAsBefore() = runTest {
        seed()
        assertThat(ask("lasagna").recipes.map { it.id }).containsExactly("lasagna", "light")
        assertThat(ask("").ask).isNull()
        assertThat(ask("").recipes).hasSize(7)
    }

    @Test fun resultsFollowEdits() = runTest {
        seed()
        t.library.observeResults(LibraryQuery("tofu")).test {
            assertThat(awaitItem().recipes).isEmpty()
            add("tofu", "Mapo tofu", listOf("tofu", "pork"), kcal = 500.0)
            while (awaitItem().recipes.map { it.id } != listOf("tofu")) Unit
            cancelAndIgnoreRemainingEvents()
        }
    }
}
