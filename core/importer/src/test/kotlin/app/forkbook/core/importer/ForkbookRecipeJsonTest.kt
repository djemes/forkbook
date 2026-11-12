package app.forkbook.core.importer

import app.forkbook.core.model.Origin
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Phase 8.10: Forkbook's own recipe JSON, as the AI template asks for it and as AI chats really answer. */
class ForkbookRecipeJsonTest {

    private val pizzaRecipe = """
        {
          "name": "Margherita pizza",
          "description": "A thin, crisp base.",
          "servings": 2,
          "yield": "2 pizzas",
          "prep_minutes": 20,
          "cook_minutes": 10,
          "total_minutes": 110,
          "cuisine": "Italian",
          "course": "Mains",
          "tags": ["pizza", "weekend"],
          "source_name": "Example Kitchen",
          "source_url": "https://example.com/margherita",
          "author": "A. Cook",
          "notes": "Heat the oven well.\nUse a stone if you have one.",
          "image": "https://example.com/pizza.jpg",
          "ingredients": [
            { "section": "Dough", "items": ["300 g flour", "190 ml warm water"] },
            { "section": "Topping", "items": ["200 g mozzarella"] }
          ],
          "steps": [
            { "section": "Dough", "items": ["Knead for 10 minutes.", "Leave to rise for 1 hour."] },
            { "section": null, "items": ["Bake at 250 °C for 10 minutes."] }
          ]
        }
    """.trimIndent()

    private fun file(vararg recipes: String, ai: Boolean = true) =
        """{"format": "forkbook-recipes", "version": 2, ${if (ai) "\"ai_converted\": true," else ""} "recipes": [${recipes.joinToString(",")}]}"""

    private val pizza = file(pizzaRecipe)

    @Test fun readsEveryField() {
        val item = RecipeJson.items(pizza).single()
        val d = item.draft
        assertThat(d.title).isEqualTo("Margherita pizza")
        assertThat(d.description).isEqualTo("A thin, crisp base.")
        assertThat(d.servings).isEqualTo(2.0)
        assertThat(d.yieldText).isEqualTo("2 pizzas")
        assertThat(listOf(d.prepMin, d.cookMin, d.totalMin)).containsExactly(20, 10, 110).inOrder()
        assertThat(d.cuisine).isEqualTo("Italian")
        assertThat(d.categories).containsExactly("Mains")
        assertThat(d.keywords).containsExactly("pizza", "weekend").inOrder()
        assertThat(d.siteName).isEqualTo("Example Kitchen")
        assertThat(d.sourceUrl).isEqualTo("https://example.com/margherita")
        assertThat(d.author).isEqualTo("A. Cook")
        assertThat(d.notes).isEqualTo("Heat the oven well.\nUse a stone if you have one.")
        assertThat(d.imageUrl).isEqualTo("https://example.com/pizza.jpg")
        assertThat(item.image).isEqualTo(JsonImage.Web("https://example.com/pizza.jpg"))
        assertThat(d.origin).isEqualTo(Origin.AI_CONVERTED)
        assertThat(d.statedNutritionJson).isNull()
    }

    @Test fun sectionsBecomeGroupsAndNullIsNoSection() {
        val d = RecipeJson.read(pizza).single()
        assertThat(d.ingredients.map { it.text to it.group }).containsExactly(
            "300 g flour" to "Dough",
            "190 ml warm water" to "Dough",
            "200 g mozzarella" to "Topping",
        ).inOrder()
        assertThat(d.steps.map { it.section }).containsExactly("Dough", "Dough", null).inOrder()
    }

    @Test fun linesStayAsWritten() {
        // A plain line is kept as written, never converted (rule 13); its parts come from the rules.
        val cups = pizza.replace("300 g flour", "2 ½ cups flour, sifted")
        assertThat(RecipeJson.read(cups).single().ingredients.first().text).isEqualTo("2 ½ cups flour, sifted")
    }

    @Test fun missingOptionalFieldsAreLeftEmpty() {
        val bare = file(
            """{"name": "Toast", "ingredients": [{"section": null, "items": ["1 slice bread"]}], "steps": [{"section": null, "items": ["Toast it."]}]}""",
            ai = false,
        )
        val item = RecipeJson.items(bare).single()
        val d = item.draft
        assertThat(d.title).isEqualTo("Toast")
        assertThat(d.isRecipe).isTrue()
        assertThat(listOf(d.description, d.servings, d.yieldText, d.prepMin, d.cuisine, d.notes, d.imageUrl, d.sourceUrl, d.author).all { it == null }).isTrue()
        assertThat(d.keywords).isEmpty()
        assertThat(d.categories).isEmpty()
        assertThat(item.image).isNull()
        assertThat(item.pdfPage).isNull()
        // Without ai_converted it's the user's own JSON, not labeled.
        assertThat(d.origin).isNull()
    }

    @Test fun whatChatsReallyWriteStillReads() {
        // No envelope, numbers as strings, flat lists, an ISO time out of habit, a comma-separated course. Without the
        // envelope, the version on a recipe says it's an answer to the current template (Phase 8.17).
        val loose = """[
            {"name": "Rice", "version": 2, "servings": "4", "prep_minutes": "PT15M", "course": "Sides, Mains", "tags": "easy, quick",
             "ingredients": ["200 g rice", "400 ml water"], "steps": ["Rinse the rice.", "Simmer for 12 minutes."]},
            {"name": "Beans", "version": "2", "yield": "Serves 6", "ingredients": [{"section": "Beans", "items": ["400 g beans"]}], "steps": [{"items": ["Cook."]}]}
        ]"""
        val (rice, beans) = RecipeJson.read(loose)
        assertThat(rice.servings).isEqualTo(4.0)
        assertThat(rice.prepMin).isEqualTo(15)
        assertThat(rice.categories).containsExactly("Sides", "Mains").inOrder()
        assertThat(rice.keywords).containsExactly("easy", "quick").inOrder()
        assertThat(rice.ingredients.map { it.group }).containsExactly(null, null)
        assertThat(rice.steps).hasSize(2)
        // "Serves 6" is servings, not a yield.
        assertThat(beans.servings).isEqualTo(6.0)
        assertThat(beans.yieldText).isNull()
        assertThat(beans.ingredients.single().group).isEqualTo("Beans")
        assertThat(beans.steps.single().text).isEqualTo("Cook.")
    }

    @Test fun aYieldThatIsntServingsLeavesServingsToSay() {
        val cookies = pizza.replace("\"servings\": 2,", "").replace("2 pizzas", "24 cookies")
        val d = RecipeJson.read(cookies).single()
        assertThat(d.servings).isNull()
        assertThat(d.yieldText).isEqualTo("24 cookies")
        assertThat(DraftChecks.check(d).needs).contains(app.forkbook.core.model.ReviewNeed.NO_SERVINGS)
    }

    @Test fun pictureFieldsInTheirOrder() {
        fun item(fields: String) = RecipeJson.items(file("""{"name": "X", $fields "ingredients": ["1 egg"], "steps": ["Cook."]}""")).single()
        // The zip's file first, the link kept to fetch when the file isn't there.
        val both = item("\"image_file\": \"photos/x.jpg\", \"image\": \"https://example.com/x.jpg\", \"image_pdf_page\": 12,")
        assertThat(both.image).isEqualTo(JsonImage.Named("photos/x.jpg"))
        assertThat(both.draft.imageUrl).isEqualTo("https://example.com/x.jpg")
        assertThat(both.pdfPage).isEqualTo(12)
        assertThat(item("\"image\": \"https://example.com/x.jpg\",").image).isEqualTo(JsonImage.Web("https://example.com/x.jpg"))
        val pageOnly = item("\"image_pdf_page\": \"7\",")
        assertThat(pageOnly.image).isNull()
        assertThat(pageOnly.pdfPage).isEqualTo(7)
        assertThat(item("\"image_pdf_page\": 0,").pdfPage).isNull()
        // A local link is no picture, and no source.
        assertThat(item("\"image\": \"file:///sdcard/x.jpg\",").draft.imageUrl).isNull()
        assertThat(item("\"source_url\": \"content://x/y\",").draft.sourceUrl).isNull()
    }

    @Test fun workingAndFailingLinksAreBothKeptHere() {
        // Whether a link works is only known when it's downloaded, after Add (PictureDownloads).
        val two = file(pizzaRecipe.replace("pizza.jpg", "missing.jpg"), pizzaRecipe)
        assertThat(RecipeJson.read(two).map { it.imageUrl }).containsExactly("https://example.com/missing.jpg", "https://example.com/pizza.jpg").inOrder()
    }

    @Test fun codeFencesAndWordsAroundAreSkipped() {
        val chat = "Here you go:\n\n```json\n$pizza\n```\nEnjoy!"
        assertThat(RecipeJson.read(chat).single().title).isEqualTo("Margherita pizza")
        assertThat(RecipeJson.read("Here: $pizza Enjoy!").single().title).isEqualTo("Margherita pizza")
    }

    @Test fun invalidJsonIsNoRecipe() {
        assertThat(RecipeJson.holdsRecipe(pizza.dropLast(30))).isFalse()
        assertThat(RecipeJson.holdsRecipe(file())).isFalse()
        assertThat(RecipeJson.holdsRecipe(file("""{"title": "No name field"}"""))).isFalse()
        assertThat(RecipeJson.holdsRecipe("""{"name": "Just a name"}""")).isFalse()
    }

    @Test fun anIncompleteRecipeIsStillFoundForReview() {
        val d = RecipeJson.read(file("""{"name": "Half", "ingredients": ["1 egg"]}""")).single()
        assertThat(d.isRecipe).isFalse()
    }

    @Test fun splitKeepsTheShapeAndTheLabel() {
        val found = RecipeJson.split(file(pizzaRecipe.replace("Margherita pizza", "Marinara pizza"), pizzaRecipe))
        assertThat(found.map { it.title }).containsExactly("Marinara pizza", "Margherita pizza").inOrder()
        val again = RecipeJson.items(found[1].text).single()
        assertThat(again.draft.title).isEqualTo("Margherita pizza")
        assertThat(again.draft.origin).isEqualTo(Origin.AI_CONVERTED)
        assertThat(again.draft.ingredients.first().group).isEqualTo("Dough")
        assertThat(again.image).isEqualTo(JsonImage.Web("https://example.com/pizza.jpg"))
    }

    @Test fun schemaOrgJsonIsLeftToItsOwnReader() {
        val schema = """{"@type": "Recipe", "name": "Soup", "recipeIngredient": ["1 leek"], "recipeInstructions": "Simmer.", "ingredients": ["ignored"]}"""
        assertThat(RecipeJson.read(schema).single().ingredients.map { it.text }).containsExactly("1 leek")
    }
}
