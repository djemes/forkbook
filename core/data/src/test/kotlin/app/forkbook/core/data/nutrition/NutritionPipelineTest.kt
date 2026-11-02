package app.forkbook.core.data.nutrition

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.TestDb
import app.forkbook.core.model.FoodSource
import app.forkbook.core.model.GramsSource
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.LibraryFilters
import app.forkbook.core.model.LibraryQuery
import app.forkbook.core.model.MatchStatus
import app.forkbook.core.model.MeasureUnit
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.NutritionFilters
import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.Recipe
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NutritionPipelineTest {
    private val t = TestDb()
    private val repo = t.repository

    @After fun close() = t.close()

    private fun recipe(id: String, servings: Double, vararg lines: String) = Recipe(
        id = id,
        title = id,
        servings = servings,
        ingredients = lines.mapIndexed { i, text -> Ingredient("$id-$i", text) },
    )

    @Test fun savingParsesMatchesAndWeighs() = runBlocking {
        val saved = repo.save(recipe("r", 4.0, "2 cups all-purpose flour", "salt, to taste", "3 large eggs"))
        val flour = saved.ingredients[0]
        assertThat(flour.quantity).isEqualTo(2.0)
        assertThat(flour.unit).isEqualTo(MeasureUnit.CUP.name)
        assertThat(flour.name).isEqualTo("all-purpose flour")
        assertThat(flour.foodId).isEqualTo("${FoodSource.USDA_BUNDLED}:168894")
        assertThat(flour.grams).isWithin(0.01).of(250.0)
        assertThat(flour.gramsSource).isEqualTo(GramsSource.USDA_PORTION)
        assertThat(flour.matchStatus).isEqualTo(MatchStatus.MATCHED)
        assertThat(saved.ingredients[1].matchStatus).isEqualTo(MatchStatus.NOT_COUNTED)
        assertThat(saved.ingredients[2].grams).isEqualTo(150.0)
        // The matched foods were snapshotted.
        assertThat(t.db.nutritionDao().food(flour.foodId!!)).isNotNull()
    }

    @Test fun summaryIsStoredForTheLibrary() = runBlocking {
        repo.save(recipe("r", 2.0, "2 cups whole milk"))
        val row = t.db.recipeDao().recipe("r")!!
        assertThat(row.nutritionStatus).isEqualTo(NutritionStatus.CALCULATED)
        assertThat(row.kcalPerServing!!).isWithin(2.0).of(148.8)
        assertThat(row.proteinGPerServing!!).isWithin(0.5).of(7.7)
    }

    @Test fun anUnmatchedLineMakesItPartial() = runBlocking {
        repo.save(recipe("r", 2.0, "2 cups whole milk", "1 cup xyzzy powder"))
        val row = t.db.recipeDao().recipe("r")!!
        assertThat(row.nutritionStatus).isEqualTo(NutritionStatus.PARTIAL)
        val stored = repo.get("r")!!
        assertThat(stored.ingredients[1].matchStatus).isEqualTo(MatchStatus.UNMATCHED)
        val result = t.nutrition.calculate(stored, t.nutrition.foodsFor(stored))
        assertThat(result.missingLines).isEqualTo(1)
        assertThat(result[NutrientKey.ENERGY_KCAL].status).isEqualTo(NutritionStatus.PARTIAL)
    }

    /** NUT-3: an import's AI hint is tried only after the database, and its amount is marked as an estimate. */
    @Test fun anAiHintMatchesWhatTheDatabaseCouldnt() = runBlocking {
        val line = Ingredient("r-0", "2 scoops mystery powder", aiName = "wheat flour, white, all-purpose", aiGrams = 60.0)
        val saved = repo.save(Recipe(id = "r", title = "r", servings = 1.0, ingredients = listOf(line)))
        val stored = saved.ingredients.single()
        assertThat(stored.foodId).isEqualTo("${FoodSource.USDA_BUNDLED}:168894")
        assertThat(stored.grams).isEqualTo(60.0)
        assertThat(stored.gramsSource).isEqualTo(GramsSource.AI_ESTIMATE)
        assertThat(stored.matchStatus).isEqualTo(MatchStatus.ESTIMATED_AMOUNT)
        // The hint isn't stored, but the food and the estimate stay while the line's text does.
        val again = repo.save(repo.get("r")!!).ingredients.single()
        assertThat(again.grams).isEqualTo(60.0)
        assertThat(again.foodId).isEqualTo(stored.foodId)
    }

    @Test fun theDatabaseWinsOverAnAiHint() = runBlocking {
        val line = Ingredient("r-0", "2 cups whole milk", aiName = "cheese, cheddar", aiGrams = 999.0)
        val stored = repo.save(Recipe(id = "r", title = "r", servings = 1.0, ingredients = listOf(line))).ingredients.single()
        assertThat(stored.gramsSource).isEqualTo(GramsSource.USDA_PORTION)
        assertThat(t.foods.food(stored.foodId!!)!!.name).contains("Milk")
    }

    @Test fun onlyLinesTheDatabaseCantPlaceNeedAHint() = runBlocking {
        assertThat(t.nutrition.needsHint("1 cup xyzzy powder")).isTrue()
        assertThat(t.nutrition.needsHint("2 scoops all-purpose flour")).isTrue()
        assertThat(t.nutrition.needsHint("2 cups whole milk")).isFalse()
        assertThat(t.nutrition.needsHint("salt, to taste")).isFalse()
    }

    @Test fun choosingAFoodIsRememberedAndKept() = runBlocking {
        val saved = repo.save(recipe("r", 1.0, "1 cup onion, chopped"))
        val sweet = t.foods.searchLocal("sweet onion").first { it.name.startsWith("Onions, sweet") }
        val chosen = repo.save(t.nutrition.choose(saved, "r-0", sweet))
        assertThat(chosen.ingredients.single().foodId).isEqualTo(sweet.id)
        // Saving again keeps the choice; a new recipe with an onion uses it too.
        assertThat(repo.save(repo.get("r")!!).ingredients.single().foodId).isEqualTo(sweet.id)
        assertThat(repo.save(recipe("other", 1.0, "2 onions")).ingredients.single().foodId).isEqualTo(sweet.id)
    }

    @Test fun userGramsAreKeptUntilTheLineChanges() = runBlocking {
        val saved = repo.save(recipe("r", 1.0, "1 onion"))
        val edited = repo.save(t.nutrition.setGrams(saved, "r-0", 200.0))
        assertThat(edited.ingredients.single().grams).isEqualTo(200.0)
        assertThat(edited.ingredients.single().gramsSource).isEqualTo(GramsSource.USER)
        assertThat(repo.save(repo.get("r")!!.copy(title = "Renamed")).ingredients.single().grams).isEqualTo(200.0)
        val changed = repo.save(repo.get("r")!!.copy(ingredients = listOf(Ingredient("r-0", "2 onions"))))
        assertThat(changed.ingredients.single().gramsSource).isEqualTo(GramsSource.USDA_PORTION)
        assertThat(changed.ingredients.single().grams).isEqualTo(220.0)
    }

    @Test fun clearingUserGramsGoesBackToTheCalculatedWeight() = runBlocking {
        val saved = repo.save(t.nutrition.setGrams(repo.save(recipe("r", 1.0, "1 onion")), "r-0", 200.0))
        val back = t.nutrition.setGrams(saved, "r-0", null)
        assertThat(back.ingredients.single().grams).isEqualTo(110.0)
    }

    @Test fun servingsChangeTheStoredSummary() = runBlocking {
        repo.save(recipe("r", 2.0, "2 cups whole milk"))
        val two = t.db.recipeDao().recipe("r")!!.kcalPerServing!!
        repo.save(repo.get("r")!!.copy(servings = 4.0))
        assertThat(t.db.recipeDao().recipe("r")!!.kcalPerServing!!).isWithin(0.01).of(two / 2)
    }

    @Test fun previewDoesntWrite() = runBlocking {
        val r = t.nutrition.resolve(recipe("r", 1.0, "1 cup sugar"), persist = false)
        assertThat(r.recipe.ingredients.single().foodId).isNotNull()
        assertThat(t.db.nutritionDao().foods(listOf(r.recipe.ingredients.single().foodId!!))).isEmpty()
        assertThat(t.nutrition.calculate(r.recipe, r.foods)[NutrientKey.ENERGY_KCAL].amount!!).isWithin(1.0).of(774.0)
    }

    @Test fun duplicateAndRestoreKeepNutrition() = runBlocking {
        repo.save(recipe("r", 2.0, "2 cups whole milk"))
        val copyId = repo.duplicate("r") { "$it (copy)" }!!
        assertThat(t.db.recipeDao().recipe(copyId)!!.nutritionStatus).isEqualTo(NutritionStatus.CALCULATED)
        val deleted = repo.delete("r")!!
        repo.restore(deleted)
        assertThat(t.db.recipeDao().recipe("r")!!.kcalPerServing).isNotNull()
    }

    @Test fun forgettingADeletedRecipeDropsItsUnusedSnapshots() = runBlocking {
        val saved = repo.save(recipe("r", 1.0, "1 cup sugar"))
        val id = saved.ingredients.single().foodId!!
        repo.forget(repo.delete("r")!!)
        assertThat(t.db.nutritionDao().food(id)).isNull()
    }

    // ---- Library filters (LIB-5)

    private suspend fun titles(n: NutritionFilters) = t.library.library(LibraryQuery(filters = LibraryFilters(nutrition = n))).map { it.title }.sorted()

    @Test fun nutritionFilters(): Unit = runBlocking {
        // Per serving: milk ≈ 149 kcal, 7.7 g protein; chicken ≈ 271 kcal (1 lb ÷ 2) with 51 g protein;
        // the partial one has at least 149 kcal.
        repo.save(recipe("milk", 2.0, "2 cups whole milk"))
        repo.save(recipe("chicken", 2.0, "1 lb boneless skinless chicken breasts"))
        repo.save(recipe("partial", 2.0, "2 cups whole milk", "1 cup xyzzy powder"))
        repo.save(recipe("empty", 2.0, "salt, to taste"))

        assertThat(titles(NutritionFilters(maxKcalPerServing = 200.0))).containsExactly("milk")
        assertThat(titles(NutritionFilters(minKcalPerServing = 140.0))).containsExactly("chicken", "milk", "partial")
        assertThat(titles(NutritionFilters(minKcalPerServing = 200.0, maxKcalPerServing = 300.0))).containsExactly("chicken")
        assertThat(titles(NutritionFilters(minProteinGPerServing = 30.0))).containsExactly("chicken")
        assertThat(titles(NutritionFilters(completeNutritionOnly = true))).containsExactly("chicken", "milk")
    }

    @Test fun nutritionFiltersCountAsActive() {
        assertThat(LibraryFilters(nutrition = NutritionFilters(minKcalPerServing = 1.0, maxKcalPerServing = 2.0)).activeCount).isEqualTo(1)
        assertThat(LibraryFilters(nutrition = NutritionFilters(minProteinGPerServing = 30.0, completeNutritionOnly = true)).activeCount).isEqualTo(2)
    }
}
