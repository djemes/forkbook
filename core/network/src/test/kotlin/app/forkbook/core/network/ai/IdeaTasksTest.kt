package app.forkbook.core.network.ai

import app.forkbook.core.model.AdaptGoal
import app.forkbook.core.model.AdaptPreset
import app.forkbook.core.model.DraftIngredient
import app.forkbook.core.model.DraftStep
import app.forkbook.core.model.MealTargets
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.RecipeDraft
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test

/** The Ask tasks (Phase 6.2): what they send, and how they read an answer, including a bad one. */
class IdeaTasksTest {

    private val targets = MealTargets(kcalMax = 650.0, proteinMinG = 30.0)

    // ---- suggest_ideas

    @Test fun ideasSendTheRequestWithItsTargetsAsFields() {
        val text = SuggestIdeasTask.userText(IdeasInput("650 kcal chicken asian", targets, maxMinutes = 30, language = "pt-BR"))
        assertThat(text).isEqualTo(
            "Language: Portuguese (Brazil)\n" +
                "Meal targets per serving: at most 650 kcal; at least 30 g protein\n" +
                "Total time: at most 30 minutes\n" +
                "Request:\n<<<\n650 kcal chicken asian\n>>>",
        )
    }

    @Test fun noTargetsNoTargetLine() {
        val text = SuggestIdeasTask.userText(IdeasInput("something comforting"))
        assertThat(text).isEqualTo("Language: English\nRequest:\n<<<\nsomething comforting\n>>>")
    }

    @Test fun readsIdeas() {
        val json = """{"ideas":[
            {"name":" Thai basil chicken ","why":"Lean and quick.","cuisine":"Thai","minutes":25,"query":"thai basil chicken  recipe"},
            {"name":"Teriyaki salmon bowl","why":null,"cuisine":null,"minutes":0,"query":null},
            {"name":"thai basil chicken","why":"Again.","query":"x"},
            {"name":"  ","why":"No name.","query":"y"}]}"""
        val ideas = SuggestIdeasTask.parse(json).value
        assertThat(ideas).containsExactly(
            RecipeIdea("Thai basil chicken", "Lean and quick.", "Thai", 25, "thai basil chicken recipe"),
            // A missing query searches for the name; a nonsense time is left out.
            RecipeIdea("Teriyaki salmon bowl", null, null, null, "Teriyaki salmon bowl"),
        ).inOrder()
    }

    @Test fun atMostFiveIdeas() {
        val json = (1..8).joinToString(",", """{"ideas":[""", "]}") { """{"name":"Dish $it","why":"w","query":"q"}""" }
        assertThat(SuggestIdeasTask.parse(json).value).hasSize(5)
    }

    @Test fun noIdeasIsABadResponse() {
        assertThrows(AiError.BadResponse::class.java) { SuggestIdeasTask.parse("""{"ideas":[]}""") }
        assertThrows(AiError.BadResponse::class.java) { SuggestIdeasTask.parse("Here are some ideas!") }
    }

    // ---- write_recipe

    private val written = """{"title":"Frango ao manjericão","description":"Rápido.","servings":2,"prep_minutes":10,"cook_minutes":15,
        "cuisine":"Tailandesa","ingredients":[
          {"text":"300 g de coxa de frango","group":null,"food":"chicken, thigh, meat only, raw","usda_query":"chicken thigh","grams":300},
          {"text":"1 colher de sopa de molho de peixe","food":"fish sauce","usda_query":"fish sauce","grams":18},
          {"text":"  ","food":"nothing"},
          {"text":"Manjericão a gosto","food":"basil, fresh","grams":0}],
        "steps":[{"text":"Doure o frango.","section":null},{"text":"Junte o molho e o manjericão."}],"notes":null}"""

    @Test fun aWrittenRecipeCarriesItsFoodHints() {
        val draft = WriteRecipeTask.parse(written).value.draft
        assertThat(draft.title).isEqualTo("Frango ao manjericão")
        assertThat(draft.servings).isEqualTo(2.0)
        assertThat(draft.prepMin).isEqualTo(10)
        assertThat(draft.ingredients).containsExactly(
            DraftIngredient("300 g de coxa de frango", aiName = "chicken, thigh, meat only, raw", aiQuery = "chicken thigh", aiGrams = 300.0),
            DraftIngredient("1 colher de sopa de molho de peixe", aiName = "fish sauce", aiQuery = "fish sauce", aiGrams = 18.0),
            // Zero grams is no estimate.
            DraftIngredient("Manjericão a gosto", aiName = "basil, fresh"),
        ).inOrder()
        assertThat(draft.steps).containsExactly(DraftStep("Doure o frango."), DraftStep("Junte o molho e o manjericão.")).inOrder()
        // Written lines aren't "added": the whole recipe is the AI's, and review says so.
        assertThat(draft.ingredients.none { it.inferred }).isTrue()
    }

    @Test fun aWrittenRecipeNeedsATitleIngredientsAndSteps() {
        assertThrows(AiError.BadResponse::class.java) { WriteRecipeTask.parse("""{"title":"Toast","servings":1,"ingredients":[],"steps":[{"text":"Toast."}]}""") }
        assertThrows(AiError.BadResponse::class.java) {
            WriteRecipeTask.parse("""{"title":" ","servings":1,"ingredients":[{"text":"bread","food":"bread"}],"steps":[{"text":"Toast."}]}""")
        }
    }

    @Test fun writeSendsTheRequestAndTheLanguage() {
        val text = WriteRecipeTask.userText(WriteInput("Thai basil chicken: lean and quick", targets, language = "en"))
        assertThat(text).startsWith("Language: English\nMeal targets per serving: at most 650 kcal; at least 30 g protein\n")
        assertThat(text).endsWith("Request:\n<<<\nThai basil chicken: lean and quick\n>>>")
    }

    @Test fun systemPromptsAreTidy() {
        // The shared rules sit inside each prompt without leaving its lines indented.
        for (task in listOf(SuggestIdeasTask, WriteRecipeTask, AdaptRecipeTask)) {
            assertThat(task.system.lines().none { it.startsWith("    ") && !it.startsWith("      ") }).isTrue()
            assertThat(task.system).contains("Never give calories")
        }
        assertThat(WriteRecipeTask.system).contains("USDA food database")
    }

    // ---- adapt_recipe

    @Test fun adaptSendsTheRecipeWhatItMissesAndTheTargets() {
        val recipe = RecipeDraft(
            title = "Lasagna",
            servings = 4.0,
            ingredients = listOf(DraftIngredient("500 g ricotta")),
            steps = listOf(DraftStep("Bake.")),
        )
        val text = AdaptRecipeTask.userText(AdaptInput(recipe, targets, misses = setOf(NutrientKey.ENERGY_KCAL, NutrientKey.PROTEIN_G), language = "en"))
        assertThat(text).contains("Meal targets per serving: at most 650 kcal; at least 30 g protein\n")
        assertThat(text).contains("What the app calculated per serving: over the calorie target; under the protein target\n")
        assertThat(text).endsWith("Recipe:\n<<<\nTitle: Lasagna\nServings: 4.0\nIngredients:\n- 500 g ricotta\nSteps:\n1. Bake.\n>>>")
    }

    @Test fun adaptSendsThePresetAsWordsAndKeepsTheRecipesLanguage() {
        val recipe = RecipeDraft(title = "Lasanha", ingredients = listOf(DraftIngredient("500 g ricota")), steps = listOf(DraftStep("Asse.")))
        val text = AdaptRecipeTask.userText(AdaptInput(recipe, goal = AdaptGoal(AdaptPreset.VEGETARIAN)))
        // No language given: the recipe keeps its own, as the system prompt says.
        assertThat(text).startsWith("Goal: make it vegetarian: no meat, poultry, fish or seafood")
        assertThat(text).doesNotContain("Language:")
        assertThat(text).doesNotContain("Meal targets")
    }

    @Test fun adaptSendsTheUsersWordsBetweenTheirOwnMarks() {
        val recipe = RecipeDraft(title = "Lasagna", ingredients = listOf(DraftIngredient("500 g ricotta")), steps = listOf(DraftStep("Bake.")))
        val have = AdaptRecipeTask.userText(AdaptInput(recipe, goal = AdaptGoal(AdaptPreset.USE_WHAT_I_HAVE, "  cottage cheese, spinach ")))
        assertThat(have).contains("Goal: make it with what the user has, changing the recipe as little as that needs. What they have:\n[[[\ncottage cheese, spinach\n]]]\n")
        val own = AdaptRecipeTask.userText(AdaptInput(recipe, goal = AdaptGoal(AdaptPreset.OWN_WORDS, "x".repeat(400))))
        assertThat(own).contains("Goal: change it as the user asks.\n[[[\n" + "x".repeat(AdaptRecipeTask.MAX_WORDS) + "\n]]]\n")
        assertThat(AdaptRecipeTask.system).contains("between [[[ and ]]]")
    }

    @Test fun aCalorieTargetGoesAsAMealTarget() {
        val recipe = RecipeDraft(title = "Lasagna", ingredients = listOf(DraftIngredient("500 g ricotta")), steps = listOf(DraftStep("Bake.")))
        val text = AdaptRecipeTask.userText(AdaptInput(recipe, MealTargets(kcalMax = 500.0), goal = AdaptGoal(AdaptPreset.CALORIE_TARGET)))
        assertThat(text).startsWith("Goal: make it fit the calorie target below.\nMeal targets per serving: at most 500 kcal\n")
    }

    @Test fun readsAnAdaptedRecipeAndItsChanges() {
        val json = """{"title":"Lighter lasagna","servings":6,"ingredients":[{"text":"400 g part-skim ricotta","food":"ricotta, part skim","grams":400}],
            "steps":[{"text":"Bake."}],"changes":["500 g ricotta → 400 g part-skim ricotta"," ",null,"4 servings → 6 servings"]}"""
        val adapted = AdaptRecipeTask.parse(json).value
        assertThat(adapted.draft.servings).isEqualTo(6.0)
        assertThat(adapted.draft.ingredients.single().aiGrams).isEqualTo(400.0)
        assertThat(adapted.changes).containsExactly("500 g ricotta → 400 g part-skim ricotta", "4 servings → 6 servings").inOrder()
    }

    @Test fun schemasAdaptToEveryService() {
        // Strict mode needs every property listed as required; it must not throw on the nested shapes.
        for (task in listOf(SuggestIdeasTask, WriteRecipeTask, AdaptRecipeTask)) {
            assertThat(AiSchemas.openAiStrict(task.schema).toString()).contains("additionalProperties")
            assertThat(AiSchemas.claude(task.schema).toString()).doesNotContain("minimum")
        }
    }
}
