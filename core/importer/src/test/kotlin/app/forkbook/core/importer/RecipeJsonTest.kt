package app.forkbook.core.importer

import app.forkbook.core.model.Origin
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RecipeJsonTest {

    private val lentils = """
        {
          "@context": "https://schema.org",
          "@type": "Recipe",
          "forkbookTemplate": 1,
          "name": "Lentil soup",
          "description": "A weeknight soup.",
          "recipeYield": "4 servings",
          "prepTime": "PT15M",
          "cookTime": "PT40M",
          "recipeCuisine": "Turkish",
          "keywords": "soup, lentils",
          "url": "https://example.com/lentil-soup",
          "image": "https://example.com/soup.jpg",
          "recipeIngredient": ["200 g red lentils", "1 onion, chopped"],
          "recipeInstructions": [
            { "@type": "HowToSection", "name": "Soup", "itemListElement": [
              { "@type": "HowToStep", "text": "Fry the onion." },
              { "@type": "HowToStep", "text": "Add the lentils and simmer." }
            ] }
          ]
        }
    """.trimIndent()

    @Test fun readsTheTemplatesAnswer() {
        val draft = RecipeJson.read(lentils).single()
        assertThat(draft.title).isEqualTo("Lentil soup")
        assertThat(draft.description).isEqualTo("A weeknight soup.")
        assertThat(draft.servings).isEqualTo(4.0)
        assertThat(draft.prepMin).isEqualTo(15)
        assertThat(draft.cookMin).isEqualTo(40)
        assertThat(draft.cuisine).isEqualTo("Turkish")
        assertThat(draft.keywords).containsExactly("soup", "lentils").inOrder()
        assertThat(draft.ingredients.map { it.text }).containsExactly("200 g red lentils", "1 onion, chopped").inOrder()
        assertThat(draft.steps.map { it.text }).containsExactly("Fry the onion.", "Add the lentils and simmer.").inOrder()
        assertThat(draft.steps.map { it.section }).containsExactly("Soup", "Soup")
        assertThat(draft.sourceUrl).isEqualTo("https://example.com/lentil-soup")
        assertThat(draft.imageUrl).isEqualTo("https://example.com/soup.jpg")
    }

    @Test fun theMarkerLabelsItAiConverted() {
        assertThat(RecipeJson.read(lentils).single().origin).isEqualTo(Origin.AI_CONVERTED)
        assertThat(RecipeJson.read(lentils.replace("\"forkbookTemplate\": 1,", "")).single().origin).isNull()
    }

    @Test fun codeFencesAndWordsAroundAreSkipped() {
        val chat = "Sure! Here is the recipe:\n\n```json\n$lentils\n```\n\nLet me know if you'd like changes."
        assertThat(RecipeJson.read(chat).single().title).isEqualTo("Lentil soup")
        assertThat(RecipeJson.read("Here it is: $lentils Enjoy!").single().title).isEqualTo("Lentil soup")
    }

    @Test fun everyRecipeIsReadNotOnlyTheFirst() {
        val two = lentils.replace("Lentil soup", "Pea soup")
        assertThat(RecipeJson.read("[$lentils, $two]").map { it.title }).containsExactly("Lentil soup", "Pea soup").inOrder()
        // One fence per recipe, as some chats answer.
        val fenced = "```json\n$lentils\n```\nand\n```json\n$two\n```"
        assertThat(RecipeJson.read(fenced).map { it.title }).containsExactly("Lentil soup", "Pea soup").inOrder()
        assertThat(RecipeJson.read("""{"@graph": [$lentils, $two]}""")).hasSize(2)
    }

    @Test fun aRecipeWithoutTypeStillCountsWhenItHasIngredients() {
        val untyped = """{"name": "Toast", "recipeIngredient": ["1 slice bread"], "recipeInstructions": "Toast it."}"""
        assertThat(RecipeJson.read(untyped).single().title).isEqualTo("Toast")
        assertThat(RecipeJson.read("""{"name": "Not a recipe"}""")).isEmpty()
    }

    @Test fun neverBringsNutritionNumbers() {
        val withNutrition = lentils.replace("\"name\": \"Lentil soup\",", "\"name\": \"Lentil soup\", \"nutrition\": {\"calories\": \"250 kcal\"},")
        assertThat(RecipeJson.read(withNutrition).single().statedNutritionJson).isNull()
    }

    @Test fun onlyWebLinksAreKept() {
        val tricked = lentils.replace("https://example.com/lentil-soup", "content://app.forkbook.files/share/x")
            .replace("https://example.com/soup.jpg", "file:///data/data/app.forkbook/shared_prefs/x.xml")
        val draft = RecipeJson.read(tricked).single()
        assertThat(draft.sourceUrl).isNull()
        assertThat(draft.imageUrl).isNull()
    }

    @Test fun splitKeepsEachRecipeReadableOnItsOwn() {
        val two = lentils.replace("Lentil soup", "Pea soup")
        val found = RecipeJson.split("[$lentils, $two]")
        assertThat(found.map { it.title }).containsExactly("Lentil soup", "Pea soup").inOrder()
        val again = RecipeJson.read(found[1].text).single()
        assertThat(again.title).isEqualTo("Pea soup")
        assertThat(again.origin).isEqualTo(Origin.AI_CONVERTED)
    }

    @Test fun plainTextAndBrokenJsonAreNotJson() {
        assertThat(RecipeJson.holdsRecipe("Lentil soup\n200 g lentils\nSimmer {about 40 min}.")).isFalse()
        assertThat(RecipeJson.holdsRecipe(lentils.dropLast(40))).isFalse()
        assertThat(RecipeJson.holdsRecipe("")).isFalse()
        assertThat(RecipeJson.holdsRecipe("[1, 2, 3]")).isFalse()
        assertThat(RecipeJson.holdsRecipe("{\"recipeIngredient\": [\"1 egg\"]}")).isTrue()
    }

    @Test fun theTemplatesShapeIsItselfReadable() {
        // An AI chat that copies the shape with a few fields filled still gives a recipe.
        val filled = RecipeJson.TEMPLATE_SHAPE.replace("\"name\": \"\"", "\"name\": \"Toast\"")
        val draft = RecipeJson.read(filled).single()
        assertThat(draft.title).isEqualTo("Toast")
        assertThat(draft.origin).isEqualTo(Origin.AI_CONVERTED)
        assertThat(draft.sourceUrl).isNull()
        assertThat(draft.imageUrl).isNull()
        assertThat(draft.prepMin).isNull()
    }
}
