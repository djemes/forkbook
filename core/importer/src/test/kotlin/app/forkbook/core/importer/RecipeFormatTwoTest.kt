package app.forkbook.core.importer

import app.forkbook.core.model.Aisle
import app.forkbook.core.model.BuyItem
import app.forkbook.core.model.FormatProblemKind
import app.forkbook.core.model.MeasureUnit
import app.forkbook.core.model.ReviewNeed
import app.forkbook.core.model.UnitSystem
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Recipe format 2 (Phase 8.17): Forkbook JSON version 2, its checks, and the versions it refuses. Every recipe is made up. */
class RecipeFormatTwoTest {

    private fun file(vararg recipes: String, version: String = "2") =
        """{"format": "forkbook-recipes", "version": $version, "ai_converted": true, "recipes": [${recipes.joinToString(",")}]}"""

    private fun recipe(vararg items: String, steps: String = """{"title": null, "items": [{"text": "Cook it."}]}""", extra: String = "") =
        """{"name": "Test dish", "servings": 2, $extra "ingredient_sections": [{"title": null, "items": [${items.joinToString(",")}]}], "step_sections": [$steps]}"""

    private val everyField = """
        {
          "name": "Lemon tart",
          "servings": 8,
          "yield": {"amount": 1, "label": "tart"},
          "unit_system": "us",
          "source": {"name": "Example Kitchen", "url": "https://example.com/tart", "author": "A. Cook"},
          "ingredient_sections": [
            {"title": "For the crust", "items": [
              {"text": "1 1/4 cups all-purpose flour", "quantity": 1.25, "unit": "cup", "name": "all-purpose flour", "aisle": "pantry"},
              {"text": "8 Tbsp cold butter, cubed", "quantity": 8, "unit": "tbsp", "name": "butter", "preparation": "cold, cubed", "aisle": "dairy_eggs"}
            ]},
            {"title": "For the filling", "items": [
              {"text": "3–4 eggs", "quantity": {"min": 3, "max": 4}, "name": "egg", "aisle": "dairy_eggs"},
              {"text": "1/2 cup lemon juice (about 3 lemons)", "quantity": 0.5, "unit": "cup", "name": "lemon juice", "note": "about 3 lemons", "aisle": "produce", "buy": {"name": "lemon", "quantity": 3}},
              {"text": "Zest of 1 lemon", "quantity": 1, "name": "lemon zest", "buy": {"name": "Lemon", "quantity": 1, "estimate": false}},
              {"text": "1 cup sugar or honey", "quantity": 1, "unit": "cup", "name": "sugar", "alternatives": ["honey"]},
              {"text": "Whipped cream, to serve (optional)", "name": "whipped cream", "optional": true},
              {"text": "Salt, to taste", "name": "salt", "to_taste": true, "aisle": "spices"}
            ]}
          ],
          "step_sections": [
            {"title": null, "items": [
              {"text": "Rub the butter into the flour and press into a tin."},
              {"text": "Bake the crust until pale gold.", "timer_minutes": 15},
              {"text": "Whisk the filling and bake again.", "timer_minutes": "22.5"}
            ]}
          ]
        }
    """.trimIndent()

    @Test fun readsEveryFieldOfFormatTwo() {
        val d = RecipeJson.read(file(everyField)).single()
        assertThat(d.servings).isEqualTo(8.0)
        assertThat(d.yieldText).isEqualTo("1 tart")
        assertThat(d.yieldAmount).isEqualTo(1.0)
        assertThat(d.yieldLabel).isEqualTo("tart")
        assertThat(d.unitSystem).isEqualTo(UnitSystem.US)
        assertThat(d.siteName).isEqualTo("Example Kitchen")
        assertThat(d.sourceUrl).isEqualTo("https://example.com/tart")
        assertThat(d.author).isEqualTo("A. Cook")
        assertThat(d.formatProblems).isEmpty()
        assertThat(d.ingredients.map { it.group }.distinct()).containsExactly("For the crust", "For the filling").inOrder()

        val byText = d.ingredients.associateBy { it.text }
        val eggs = byText.getValue("3–4 eggs").parts!!
        assertThat(eggs.quantity to eggs.quantityMax).isEqualTo(3.0 to 4.0)
        assertThat(eggs.unit).isNull()
        val juice = byText.getValue("1/2 cup lemon juice (about 3 lemons)").parts!!
        assertThat(juice.unit).isEqualTo(MeasureUnit.CUP)
        assertThat(juice.note).isEqualTo("about 3 lemons")
        assertThat(juice.aisle).isEqualTo(Aisle.PRODUCE)
        assertThat(juice.buy).isEqualTo(BuyItem("lemon", 3.0))
        // A buy name is a canonical name too.
        assertThat(byText.getValue("Zest of 1 lemon").parts!!.buy).isEqualTo(BuyItem("lemon", 1.0))
        assertThat(byText.getValue("1 cup sugar or honey").parts!!.alternatives).containsExactly("honey")
        assertThat(byText.getValue("Whipped cream, to serve (optional)").parts!!.optional).isTrue()
        val salt = byText.getValue("Salt, to taste").parts!!
        assertThat(salt.toTaste).isTrue()
        assertThat(salt.quantity).isNull()
        assertThat(d.steps.map { it.timerSeconds }).containsExactly(null, 900, 1350).inOrder()
        // Lines are kept exactly as written (rule 13).
        assertThat(byText.keys).contains("8 Tbsp cold butter, cubed")
    }

    @Test fun whatTheSourceLeftOutIsFilledByTheRules() {
        val d = RecipeJson.read(file(recipe("""{"text": "2 Tbsp EVOO", "quantity": 2, "unit": "tbsp"}""", """{"text": "3 tbsp lemon juice"}"""))).single()
        val oil = d.ingredients[0].parts!!
        assertThat(oil.name).isEqualTo("extra virgin olive oil")
        assertThat(oil.aisle).isEqualTo(Aisle.PANTRY)
        val juice = d.ingredients[1].parts!!
        assertThat(juice.quantity).isEqualTo(3.0)
        assertThat(juice.unit).isEqualTo(MeasureUnit.TABLESPOON)
        assertThat(juice.buy).isEqualTo(BuyItem("lemon", 1.5, estimate = true))
        assertThat(d.formatProblems).isEmpty()
    }

    @Test fun aWordAChatWritesOutOfHabitIsStillItsUnit() {
        val d = RecipeJson.read(file(recipe("""{"text": "2 tablespoons butter", "quantity": 2, "unit": "Tablespoons", "name": "butter"}"""))).single()
        assertThat(d.ingredients.single().parts!!.unit).isEqualTo(MeasureUnit.TABLESPOON)
        assertThat(d.formatProblems).isEmpty()
    }

    @Test fun eachKindOfMistakeKeepsItsLineAndGoesToReview() {
        val d = RecipeJson.read(
            file(
                recipe(
                    """{"text": "1 glug olive oil", "quantity": 1, "unit": "glug", "name": "olive oil"}""",
                    """{"quantity": 2, "unit": "tbsp", "name": "butter"}""",
                    """{"text": "4–3 eggs", "quantity": {"min": 4, "max": 3}, "name": "egg"}""",
                    """{"text": "1 lemon", "quantity": 1, "name": "lemon", "aisle": "fruit_stand"}""",
                    """{"text": "Juice of 1 lime", "quantity": 1, "name": "lime juice", "buy": {"quantity": 1}}""",
                    """{"text": "1 cup rice", "quantity": "lots", "unit": "cup", "name": "rice"}""",
                    """42""",
                    """{"note": "nothing else"}""",
                ),
            ),
        ).single()
        val kinds = d.formatProblems.map { it.kind to it.line }
        assertThat(kinds).containsAtLeast(
            FormatProblemKind.UNIT to "1 glug olive oil",
            FormatProblemKind.TEXT_MISSING to "2 tbsp butter",
            FormatProblemKind.QUANTITY to "4–3 eggs",
            FormatProblemKind.AISLE to "1 lemon",
            FormatProblemKind.BUY to "Juice of 1 lime",
            FormatProblemKind.QUANTITY to "1 cup rice",
        )
        assertThat(d.formatProblems.map { it.kind }).contains(FormatProblemKind.UNREADABLE)
        assertThat(d.formatProblems.first { it.kind == FormatProblemKind.UNIT }.value).isEqualTo("glug")
        // Nothing is dropped: every line with words is still there, and what failed is left to the rules.
        assertThat(d.ingredients.map { it.text }).containsAtLeast("1 glug olive oil", "2 tbsp butter", "4–3 eggs", "1 lemon", "Juice of 1 lime", "1 cup rice", "42")
        val eggs = d.ingredients.first { it.text == "4–3 eggs" }.parts!!
        assertThat(eggs.quantity).isEqualTo(4.0)
        assertThat(d.ingredients.first { it.text == "Juice of 1 lime" }.parts!!.buy).isEqualTo(BuyItem("lime", 1.0))
        assertThat(DraftChecks.check(d).needs).contains(ReviewNeed.FORMAT)
    }

    @Test fun nutritionInAnAiFileIsNeverRead() {
        // Rule 2: numbers from a chat would be made up, so they aren't read at all.
        val nutrition = """"nutrition_per_serving": {"calories": 120}, "nutrition": {"calories": 120},"""
        val d = RecipeJson.read(file(recipe("""{"text": "1 egg", "quantity": 1, "name": "egg"}""", extra = nutrition))).single()
        assertThat(d.statedNutritionJson).isNull()
    }

    @Test fun aCleanFormatTwoRecipeNeedsNoReview() {
        val d = RecipeJson.read(file(recipe("""{"text": "2 eggs", "quantity": 2, "name": "egg"}""", """{"text": "Salt, to taste", "name": "salt", "to_taste": true}"""))).single()
        assertThat(DraftChecks.check(d).needs).isEmpty()
    }

    // ---- Versions

    @Test fun versionTwoIsRead() {
        assertThat(RecipeJson.refusal(file(everyField))).isNull()
        assertThat(RecipeJson.count(file(everyField))).isEqualTo(1)
    }

    @Test fun anOlderTemplatesAnswerIsRefusedWhole() {
        val older = """{"name": "Rice", "ingredients": [{"section": null, "items": ["200 g rice"]}], "steps": ["Simmer."]}"""
        for (text in listOf(file(older, version = "1"), file(older, version = "\"1\""), """{"format": "forkbook-recipes", "recipes": [$older]}""", "[$older]", older)) {
            assertThat(RecipeJson.refusal(text)).isEqualTo(JsonRefusal.OLDER_TEMPLATE)
            assertThat(RecipeJson.read(text)).isEmpty()
            assertThat(RecipeJson.holdsRecipe(text)).isFalse()
        }
    }

    @Test fun aNewerVersionSaysToUpdate() {
        val text = file(everyField, version = "3")
        assertThat(RecipeJson.refusal(text)).isEqualTo(JsonRefusal.NEWER_VERSION)
        assertThat(RecipeJson.read(text)).isEmpty()
    }

    @Test fun formatTwoWithoutTheEnvelopeStillReads() {
        // A chat that drops the envelope but writes format 2's own fields wrote format 2.
        assertThat(RecipeJson.read("[$everyField]").single().title).isEqualTo("Lemon tart")
        assertThat(RecipeJson.refusal(everyField)).isNull()
    }

    @Test fun schemaOrgWithNoVersionIsReadAndSplitLater() {
        val schema = """{"@type": "Recipe", "name": "Soup", "recipeYield": "4", "recipeIngredient": ["3 Tablespoons EVOO", "2 leeks, sliced"], "recipeInstructions": "Simmer."}"""
        assertThat(RecipeJson.refusal(schema)).isNull()
        val d = RecipeJson.read(schema).single()
        assertThat(d.ingredients.map { it.text }).containsExactly("3 Tablespoons EVOO", "2 leeks, sliced").inOrder()
        // No parts from the source: the rules split each line when it's saved.
        assertThat(d.ingredients.map { it.parts }).containsExactly(null, null)
        assertThat(DraftChecks.check(d).needs).doesNotContain(ReviewNeed.UNCLEAR_LINES)
    }

    @Test fun anAmbiguousSchemaOrgLineSendsItsRecipeToReviewWithItsText() {
        val schema = """{"@type": "Recipe", "name": "Stew", "recipeYield": "4", "recipeIngredient": ["2 x", "1 onion"], "recipeInstructions": "Simmer."}"""
        val d = RecipeJson.read(schema).single()
        val check = DraftChecks.check(d)
        assertThat(check.needs).contains(ReviewNeed.UNCLEAR_LINES)
        assertThat(check.unclear).containsExactly("2 x")
    }
}
