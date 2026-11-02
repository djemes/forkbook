package app.forkbook.core.domain.ask

import app.forkbook.core.model.MealTargets
import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.Origin
import app.forkbook.core.model.RecipeSummary
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AskRankingTest {

    private fun recipe(
        id: String,
        kcal: Double? = null,
        protein: Double? = null,
        status: NutritionStatus? = NutritionStatus.CALCULATED,
        origin: Origin = Origin.MANUAL,
        parent: String? = null,
        carbs: Double? = null,
        fat: Double? = null,
    ) = RecipeSummary(
        id = id, title = id, coverImagePath = null, origin = origin, sourcePlatform = null, isFavorite = false,
        personalOnly = false, totalMin = null, servings = 4.0, cuisine = null, createdAt = 0, lastCookedAt = null,
        kcalPerServing = kcal, proteinGPerServing = protein, nutritionStatus = status, parentRecipeId = parent,
        carbsGPerServing = carbs, fatGPerServing = fat,
    )

    private val target650 = MealTargets(kcalMax = 650.0)

    @Test fun underTheLimitFitsWhole() {
        assertThat(AskRanking.fit(recipe("a", kcal = 600.0), target650)).isEqualTo(AskFit.Whole)
    }

    @Test fun overTheLimitFitsAtASmallerServing() {
        assertThat(AskRanking.fit(recipe("a", kcal = 800.0), target650)).isEqualTo(AskFit.Portion(0.75))
        assertThat(AskRanking.fit(recipe("a", kcal = 1200.0), target650)).isEqualTo(AskFit.Portion(0.5))
        assertThat(AskRanking.fit(recipe("a", kcal = 1400.0), target650)).isNull()
    }

    @Test fun onlyCalculatedCaloriesCanBeUnderALimit() {
        assertThat(AskRanking.fit(recipe("a", kcal = 300.0, status = NutritionStatus.PARTIAL), target650)).isNull()
        assertThat(AskRanking.fit(recipe("a", kcal = null, status = null), target650)).isNull()
    }

    @Test fun proteinIsCountedAtTheSmallerServing() {
        val targets = MealTargets(kcalMax = 600.0, proteinMinG = 30.0)
        assertThat(AskRanking.fit(recipe("a", kcal = 800.0, protein = 36.0), targets)).isNull()
        assertThat(AskRanking.fit(recipe("a", kcal = 800.0, protein = 44.0), targets)).isEqualTo(AskFit.Portion(0.75))
        // A partial protein number is a lower bound, so it can meet a minimum.
        val partial = recipe("p", protein = 31.0, status = NutritionStatus.PARTIAL)
        assertThat(AskRanking.fit(partial, MealTargets(proteinMinG = 30.0))).isEqualTo(AskFit.Whole)
    }

    @Test fun carbsAndFatAreLimitsCountedAtTheSmallerServing() {
        val lowCarb = MealTargets(carbsMaxG = 30.0)
        assertThat(AskRanking.fit(recipe("a", carbs = 25.0), lowCarb)).isEqualTo(AskFit.Whole)
        assertThat(AskRanking.fit(recipe("a", carbs = 45.0), lowCarb)).isNull()
        // At ¾ of a serving, 36 g of carbs is 27 g.
        val both = MealTargets(kcalMax = 600.0, carbsMaxG = 30.0)
        assertThat(AskRanking.fit(recipe("a", kcal = 800.0, carbs = 36.0), both)).isEqualTo(AskFit.Portion(0.75))
        // A partial number is a lower bound, so it can't be under a limit.
        assertThat(AskRanking.fit(recipe("a", carbs = 10.0, status = NutritionStatus.PARTIAL), lowCarb)).isNull()
        assertThat(AskRanking.fit(recipe("a", fat = 9.0), MealTargets(fatMaxG = 15.0))).isEqualTo(AskFit.Whole)
        assertThat(AskRanking.fit(recipe("a", fat = null), MealTargets(fatMaxG = 15.0))).isNull()
    }

    @Test fun aLighterVersionThatFitsIsOffered() {
        val lasagna = recipe("lasagna", kcal = 1500.0)
        val lighter = recipe("light", kcal = 560.0, origin = Origin.AI_ADAPTED, parent = "lasagna")
        assertThat(AskRanking.fit(lasagna, target650, listOf(lighter))).isEqualTo(AskFit.Lighter("light"))
        val duplicate = recipe("copy", kcal = 560.0, origin = Origin.MANUAL, parent = "lasagna")
        assertThat(AskRanking.fit(lasagna, target650, listOf(duplicate))).isNull()
    }

    @Test fun moreMatchedWordsFirstThenThePartialOnes() {
        val request = AskParser.parse("chicken vegetables")
        val all = listOf(recipe("veg"), recipe("both"), recipe("chicken"), recipe("none"))
        val hits = listOf(setOf("both", "chicken"), setOf("both", "veg"))
        val r = AskRanking.rank(request, all, hits)
        assertThat(r.recipes.map { it.id }).containsExactly("both", "veg", "chicken").inOrder()
        assertThat(r.fullMatches).isEqualTo(1)
    }

    @Test fun oneWordHasNoPartialSection() {
        val r = AskRanking.rank(AskParser.parse("chicken"), listOf(recipe("a"), recipe("b")), listOf(setOf("b")))
        assertThat(r.recipes.map { it.id }).containsExactly("b")
        assertThat(r.fullMatches).isEqualTo(1)
    }

    @Test fun wholeServingsComeBeforeSmallerOnesAndHintsAreKept() {
        val request = AskParser.parse("650 kcal")
        val all = listOf(recipe("big", kcal = 800.0), recipe("small", kcal = 500.0), recipe("huge", kcal = 2000.0))
        val r = AskRanking.rank(request, all, emptyList())
        assertThat(r.recipes.map { it.id }).containsExactly("small", "big").inOrder()
        assertThat(r.fits).containsExactly("big", AskFit.Portion(0.75))
    }

    @Test fun withAProteinTargetMoreProteinComesFirst() {
        val request = AskParser.parse("high protein")
        val all = listOf(recipe("a", protein = 32.0), recipe("b", protein = 50.0), recipe("c", protein = 10.0))
        assertThat(AskRanking.rank(request, all, emptyList()).recipes.map { it.id }).containsExactly("b", "a").inOrder()
    }

    @Test fun mealsRankButNeverHide() {
        val request = AskParser.parse("quick dinner")
        val all = listOf(recipe("a"), recipe("b"))
        val r = AskRanking.rank(request, all, listOf(setOf("b")))
        assertThat(r.recipes.map { it.id }).containsExactly("b", "a").inOrder()
    }

    @Test fun withoutLeavesOut() {
        val r = AskRanking.rank(AskParser.parse("without nuts"), listOf(recipe("a"), recipe("b")), emptyList(), excluded = setOf("a"))
        assertThat(r.recipes.map { it.id }).containsExactly("b")
    }

    @Test fun similarRecipesShareIngredients() {
        val lasagna = AskRanking.ingredientWords(listOf("lasagna noodles", "ricotta cheese", "ground beef", "salt"))
        val ziti = AskRanking.ingredientWords(listOf("ziti", "ricotta cheese", "ground beef", "olive oil"))
        val cake = AskRanking.ingredientWords(listOf("flour", "sugar", "eggs"))
        assertThat(AskRanking.similarity(lasagna, ziti, sameCuisine = true)).isGreaterThan(AskRanking.SIMILAR_ENOUGH)
        assertThat(AskRanking.similarity(lasagna, cake, sameCuisine = false)).isLessThan(AskRanking.SIMILAR_ENOUGH)
    }
}
