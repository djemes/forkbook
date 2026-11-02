package app.forkbook.core.network.ai

import app.forkbook.core.model.DraftField
import app.forkbook.core.model.DraftIngredient
import app.forkbook.core.model.DraftStep
import app.forkbook.core.model.RecipeDraft
import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertThrows
import org.junit.Test

/** The link-import tasks: what they send, and how they read an answer, including a bad one. */
class RecipeTasksTest {

    // ---- parse_recipe

    @Test fun readsARecipeAsWritten() {
        val json = """{"is_recipe":true,"title":" Bolo de cenoura ","servings":8,"prep_minutes":20,"cook_minutes":40,
            "ingredients":[{"text":"3 cenouras","group":"Massa","inferred":false},{"text":"  "},{"text":"2 xícaras de açúcar"}],
            "steps":[{"text":"Bata tudo.","section":null},{"text":"Asse por 40 minutos."}],"filled_in":[]}"""
        val parsed = ParseRecipeTask.parse(json).value
        assertThat(parsed.isRecipe).isTrue()
        with(parsed.draft) {
            assertThat(title).isEqualTo("Bolo de cenoura")
            assertThat(servings).isEqualTo(8.0)
            assertThat(prepMin).isEqualTo(20)
            assertThat(ingredients).containsExactly(DraftIngredient("3 cenouras", "Massa"), DraftIngredient("2 xícaras de açúcar")).inOrder()
            assertThat(steps.map { it.text }).containsExactly("Bata tudo.", "Asse por 40 minutos.").inOrder()
            assertThat(aiFilled).isEmpty()
        }
    }

    @Test fun noRecipeIsAnEmptyDraft() {
        val parsed = ParseRecipeTask.parse("""{"is_recipe":false,"ingredients":[],"steps":[]}""").value
        assertThat(parsed.isRecipe).isFalse()
        assertThat(parsed.draft).isEqualTo(RecipeDraft())
        // Lines with no recipe flag are still nothing to review.
        assertThat(ParseRecipeTask.parse("""{"is_recipe":true,"ingredients":[],"steps":[]}""").value.isRecipe).isFalse()
    }

    @Test fun whatTheModelAddedIsMarked() {
        val json = """{"is_recipe":true,"title":"Garlic noodles","servings":2,"ingredients":[{"text":"200 g noodles"},
            {"text":"1 tbsp oil","inferred":true}],"steps":[{"text":"Boil the noodles.","inferred":true}],
            "filled_in":["servings","title","nonsense"]}"""
        val draft = ParseRecipeTask.parse(json).value.draft
        assertThat(draft.ingredients.map { it.inferred }).containsExactly(false, true).inOrder()
        assertThat(draft.steps.single()).isEqualTo(DraftStep("Boil the noodles.", inferred = true))
        assertThat(draft.aiFilled).containsExactly(DraftField.SERVINGS, DraftField.TITLE)
    }

    /** OpenAI's strict mode sends null for every optional field. */
    @Test fun nullsFromStrictModeReadAsMissing() {
        val json = """{"is_recipe":true,"title":"Toast","description":null,"servings":null,"yield_text":null,"prep_minutes":null,
            "cook_minutes":0,"total_minutes":null,"cuisine":null,"ingredients":[{"text":"1 slice bread","group":null,"inferred":null}],
            "steps":[{"text":"Toast it.","section":null,"inferred":null}],"notes":null,"filled_in":null}"""
        val draft = ParseRecipeTask.parse(json).value.draft
        assertThat(draft.servings).isNull()
        assertThat(draft.cookMin).isNull()
        assertThat(draft.ingredients.single().inferred).isFalse()
    }

    @Test fun nonsenseNumbersAreDropped() {
        val json = """{"is_recipe":true,"servings":-2,"total_minutes":999999,"ingredients":[{"text":"salt"}],"steps":[{"text":"Salt it."}]}"""
        val draft = ParseRecipeTask.parse(json).value.draft
        assertThat(draft.servings).isNull()
        assertThat(draft.totalMin).isNull()
    }

    @Test fun anUnreadableAnswerIsABadResponse() {
        assertThrows(AiError.BadResponse::class.java) { ParseRecipeTask.parse("I can't help with that.") }
    }

    @Test fun theTextSaysTheModeAndFencesTheSource() {
        val read = ParseRecipeTask.userText(ParseRecipeInput("2 eggs\nBeat them.", knownTitle = "Eggs"))
        assertThat(read).startsWith("Mode: read\nTitle: Eggs\n")
        assertThat(read).endsWith("Text:\n<<<\n2 eggs\nBeat them.\n>>>")
        assertThat(ParseRecipeTask.userText(ParseRecipeInput("x", fill = true))).startsWith("Mode: fill\n")
    }

    @Test fun aCorrectionSendsThePreviousRecipeAndTheUsersWords() {
        val previous = RecipeDraft(title = "Pancakes", servings = 4.0, ingredients = listOf(DraftIngredient("2 eggs")), steps = listOf(DraftStep("Mix.")))
        val text = ParseRecipeTask.userText(ParseRecipeInput("source", previous = previous, correction = "It serves 2"))
        assertThat(text).startsWith("Mode: correct\n")
        assertThat(text).contains("Title: Pancakes\nServings: 4.0\n")
        assertThat(text).contains("- 2 eggs\n")
        assertThat(text).contains("1. Mix.\n")
        assertThat(text).contains("The user's correction:\n<<<\nIt serves 2\n>>>")
    }

    // ---- find_source

    @Test fun aGuessIsReadAndItsQueryTidied() {
        val guess = FindSourceTask.parse("""{"dish":"Miso ramen","creator":"Ana","site":null,"query":"  ana   miso ramen\nrecipe "}""").value
        assertThat(guess).isEqualTo(SourceGuess("Miso ramen", "Ana", null, "ana miso ramen recipe"))
    }

    @Test fun aGuessWithoutAQueryIsUnusable() {
        assertThrows(AiError.BadResponse::class.java) { FindSourceTask.parse("""{"dish":"Ramen"}""") }
    }

    // ---- normalize_ingredients

    @Test fun hintsPointBackAtTheirLines() {
        val json = """{"items":[{"line":2,"food":"wheat flour, white, all-purpose","usda_query":"flour all purpose","grams":240},
            {"line":1,"food":"carrots, raw","grams":-3},{"line":0,"food":"nothing"},{"line":2,"food":"duplicate"},{"line":3,"food":" "}]}"""
        val hints = NormalizeIngredientsTask.parse(json).value
        assertThat(hints).containsExactly(
            IngredientHint(1, "wheat flour, white, all-purpose", "flour all purpose", 240.0),
            IngredientHint(0, "carrots, raw", null, null),
        )
    }

    @Test fun linesAreNumberedFromOne() {
        assertThat(NormalizeIngredientsTask.userText(listOf("3 cenouras", "2 xícaras de farinha")))
            .isEqualTo("Lines:\n<<<\n1. 3 cenouras\n2. 2 xícaras de farinha\n>>>")
    }

    // ---- Every task, every service

    @Test fun shortAnswersAskForLess() {
        assertThat(FindSourceTask.request(FindSourceInput("x", null, null), "m").outputCap(4096)).isEqualTo(256)
        assertThat(ParseRecipeTask.request(ParseRecipeInput("x"), "m").outputCap(4096)).isEqualTo(4096)
        assertThat(NormalizeIngredientsTask.request(listOf("x"), "m").outputCap(1024)).isEqualTo(1024)
    }

    @Test fun noTaskSendsBodyOrHealthData() {
        val http = AiHttpClientFactory.create("t")
        val requests = listOf(
            ParseRecipeTask.request(ParseRecipeInput("2 eggs", previous = RecipeDraft(title = "Eggs"), correction = "more salt"), "m"),
            FindSourceTask.request(FindSourceInput("so good", "Ramen", "ana"), "m"),
            NormalizeIngredientsTask.request(listOf("2 eggs"), "m"),
        )
        val forbidden = setOf("weight", "weight_kg", "goal", "age", "sex", "gender", "height", "birth_date", "bmi", "body_fat", "health")
        for (r in requests) {
            val bodies = listOf(
                ClaudeProvider(http, { "k" }, "m").requestBody(r),
                GeminiProvider(http, { "k" }, "m", "low").requestBody(r),
                OpenAiCompatProvider(http, { "k" }, "m", "https://x.test").requestBody(r),
            )
            for (body in bodies) assertThat(keys(body).intersect(forbidden)).isEmpty()
        }
    }

    @Test fun strictSchemasRequireEveryField() {
        for (task in listOf<AiTask<*, *>>(ParseRecipeTask, FindSourceTask, NormalizeIngredientsTask)) {
            val strict = AiSchemas.openAiStrict(task.schema).toString()
            assertThat(strict).doesNotContain("minimum")
            assertThat(strict).contains("\"additionalProperties\":false")
        }
    }

    private fun keys(e: JsonElement): Set<String> = when (e) {
        is JsonObject -> e.keys + e.values.flatMap { keys(it) }
        is JsonArray -> e.flatMap { keys(it) }.toSet()
        is JsonPrimitive -> emptySet()
    }
}
