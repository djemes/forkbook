package app.forkbook.core.data.nutrition

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.FakeAi
import app.forkbook.core.data.TestDb
import app.forkbook.core.data.ai.AiRun
import app.forkbook.core.model.GramsSource
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.MatchStatus
import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.Recipe
import app.forkbook.core.network.ai.IngredientHint
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/** "Let AI match the rest" (NUT-9): what's sent, what changes, and what never does. */
@RunWith(AndroidJUnit4::class)
class AiIngredientMatcherTest {
    private val t = TestDb()
    private val ai = FakeAi().apply { isAvailable = true }
    private val matcher = AiIngredientMatcher(ai, t.repository)

    @After fun close() = t.close()

    private val lines = listOf("200 g white rice", "1 zzzqq", "2 xxyyx", "salt to taste")

    private suspend fun save() = t.repository.save(
        Recipe(id = "r", title = "Rice", servings = 2.0, ingredients = lines.mapIndexed { i, text -> Ingredient("i$i", text) }),
    )

    private suspend fun line(id: String) = t.repository.get("r")!!.ingredients.first { it.id == id }

    private fun answer(vararg hints: IngredientHint) {
        ai.answers["normalize_ingredients"] = { FakeAi.answer(hints.toList()) }
    }

    @Test fun onlyTheLinesThatArentCountedAreSent() = runTest {
        save()
        answer()
        matcher.match("r")
        assertThat(ai.asked).containsExactly("normalize_ingredients" to listOf("1 zzzqq", "2 xxyyx"))
    }

    @Test fun theDatabaseGivesTheNumbersAndAnEstimatedAmountIsMarked() = runTest {
        val before = save()
        // The onion's amount is the AI's guess of 999 g, but the database knows what one weighs, and that wins.
        answer(IngredientHint(0, "Onions, raw", "onion", 999.0), IngredientHint(1, "Wheat flour, white, all-purpose", "flour", 55.0))
        assertThat(matcher.match("r")).isEqualTo(AiMatchResult.Done(2, 2))
        val onion = line("i1")
        assertThat(onion.foodId).isNotNull()
        assertThat(onion.gramsSource).isEqualTo(GramsSource.USDA_PORTION)
        assertThat(onion.grams!!).isLessThan(300.0)
        assertThat(onion.originalText).isEqualTo("1 zzzqq")
        val flour = line("i2")
        assertThat(flour.foodId).isNotNull()
        assertThat(flour.grams).isEqualTo(55.0)
        assertThat(flour.gramsSource).isEqualTo(GramsSource.AI_ESTIMATE)
        assertThat(flour.matchStatus).isEqualTo(MatchStatus.ESTIMATED_AMOUNT)
        // The line that already counted is as it was.
        assertThat(line("i0")).isEqualTo(before.ingredients.first())
        assertThat(t.db.recipeDao().recipe("r")!!.nutritionStatus).isEqualTo(NutritionStatus.CALCULATED)
    }

    @Test fun whatTheAiCantPlaceStaysForTheUser() = runTest {
        save()
        answer(IngredientHint(0, "Onions, raw", "onion", 110.0), IngredientHint(7, "Made up", null, 5.0))
        assertThat(matcher.match("r")).isEqualTo(AiMatchResult.Done(1, 2))
        assertThat(line("i2").matchStatus).isEqualTo(MatchStatus.UNMATCHED)
        assertThat(t.db.recipeDao().recipe("r")!!.nutritionStatus).isEqualTo(NutritionStatus.PARTIAL)
    }

    @Test fun aFoodTheUserChoseWhileItAskedStays() = runTest {
        save()
        val butter = t.foods.searchLocal("butter").first()
        ai.answers["normalize_ingredients"] = { FakeAi.answer(listOf(IngredientHint(0, "Onions, raw", "onion", 110.0))) }
        val slow = object : app.forkbook.core.data.ai.AiTasks by ai {
            override suspend fun <I, O> run(
                task: app.forkbook.core.network.ai.AiTask<I, O>,
                input: I,
                only: String?,
                ignoreCooldown: Boolean,
                onAttempt: suspend (app.forkbook.core.model.AiProfile) -> Unit,
                onResult: suspend (app.forkbook.core.network.ai.AiChain.Attempt) -> Unit,
                onSent: (() -> Unit)?,
            ): AiRun<O> {
                val recipe = t.repository.get("r")!!
                val chosen = t.nutrition.choose(recipe, "i1", butter)
                t.repository.save(t.nutrition.setGrams(chosen, "i1", 10.0))
                return ai.run(task, input, only, ignoreCooldown, onAttempt, onResult, onSent)
            }
        }
        AiIngredientMatcher(slow, t.repository).match("r")
        assertThat(line("i1").foodId).isEqualTo(butter.id)
        assertThat(line("i1").grams).isEqualTo(10.0)
    }

    @Test fun withoutAnAiNothingIsSentOrChanged() = runTest {
        val before = save()
        ai.isAvailable = false
        assertThat(matcher.match("r")).isEqualTo(AiMatchResult.NotReady(off = false))
        ai.isAvailable = true
        ai.answers["normalize_ingredients"] = { AiRun.NeedsConsent(FakeAi.GEMINI) }
        assertThat(matcher.match("r")).isEqualTo(AiMatchResult.NeedsConsent(FakeAi.GEMINI))
        ai.answers["normalize_ingredients"] = { AiRun.Off }
        assertThat(matcher.match("r")).isEqualTo(AiMatchResult.NotReady(off = true))
        assertThat(t.repository.get("r")).isEqualTo(t.repository.get("r")!!.copy(ingredients = before.ingredients))
    }
}
