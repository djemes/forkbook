package app.forkbook.core.importer

import app.forkbook.core.model.RecipeDraft
import app.forkbook.core.model.DraftIngredient
import app.forkbook.core.model.DraftStep
import app.forkbook.core.model.ReviewNeed
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.util.Base64

/** Phase 8.8: many recipes in one file, with their pictures and ingredient groups, and what sends one to review. */
class BulkJsonTest {

    private val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) + ByteArray(300) { it.toByte() }
    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()) + ByteArray(300)
    private val webp = "RIFF".encodeToByteArray() + byteArrayOf(0, 0, 0, 0) + "WEBPVP8 ".encodeToByteArray() + ByteArray(300)

    private fun recipe(name: String, image: String? = null, servings: String = "4 servings", ingredients: String = "\"200 g rice\", \"1 onion\"") = """
        {
          "@type": "Recipe",
          "name": "$name",
          "recipeYield": "$servings",
          ${image?.let { "\"image\": \"$it\"," }.orEmpty()}
          "recipeIngredient": [$ingredients],
          "recipeInstructions": [{ "@type": "HowToStep", "text": "Cook it." }]
        }
    """.trimIndent()

    @Test fun ingredientSectionsReadLikeStepSections() {
        val json = """
            {
              "@type": "Recipe",
              "name": "Pizza",
              "recipeIngredient": [
                "1 tbsp olive oil",
                { "@type": "HowToSection", "name": "Dough", "itemListElement": ["500 g flour", { "@type": "HowToItem", "text": "325 ml water" }] },
                { "@type": "HowToSection", "name": "Toppings", "itemListElement": ["200 g mozzarella"] }
              ],
              "recipeInstructions": ["Make the dough.", "Bake."]
            }
        """.trimIndent()
        val draft = RecipeJson.read(json).single()
        assertThat(draft.ingredients.map { it.text }).containsExactly("1 tbsp olive oil", "500 g flour", "325 ml water", "200 g mozzarella").inOrder()
        assertThat(draft.ingredients.map { it.group }).containsExactly(null, "Dough", "Dough", "Toppings").inOrder()
    }

    @Test fun plainStringIngredientsStillRead() {
        assertThat(RecipeJson.read(recipe("Rice")).single().ingredients).containsExactly(DraftIngredient("200 g rice"), DraftIngredient("1 onion")).inOrder()
    }

    @Test fun aDataUriPictureIsItsBytes() {
        val uri = "data:image/png;base64," + Base64.getEncoder().encodeToString(png)
        val item = RecipeJson.items(recipe("Rice", uri)).single()
        assertThat((item.image as JsonImage.Inline).bytes).isEqualTo(png)
        // Not a link: nothing to fetch.
        assertThat(item.draft.imageUrl).isNull()
    }

    @Test fun plainBase64AndUrlSafeBase64AreReadToo() {
        val plain = RecipeJson.items(recipe("Rice", Base64.getEncoder().encodeToString(jpeg))).single().image
        assertThat((plain as JsonImage.Inline).bytes).isEqualTo(jpeg)
        val urlSafe = RecipeJson.items(recipe("Rice", Base64.getUrlEncoder().encodeToString(webp))).single().image
        assertThat((urlSafe as JsonImage.Inline).bytes).isEqualTo(webp)
    }

    @Test fun anImageObjectAndAListGiveTheirFirstPicture() {
        val json = """{"@type":"Recipe","name":"A","recipeIngredient":["1 egg"],"image":[{"@type":"ImageObject","url":"https://example.com/a.jpg"}]}"""
        val item = RecipeJson.items(json).single()
        assertThat(item.image).isEqualTo(JsonImage.Web("https://example.com/a.jpg"))
        assertThat(item.draft.imageUrl).isEqualTo("https://example.com/a.jpg")
    }

    @Test fun aFileNameIsForAZip() {
        assertThat(RecipeJson.items(recipe("Rice", "images/rice.JPG")).single().image).isEqualTo(JsonImage.Named("images/rice.JPG"))
    }

    @Test fun brokenPictureDataIsBrokenNotAnError() {
        // Base64 of something that isn't a picture.
        val text = Base64.getEncoder().encodeToString(ByteArray(400) { 7 })
        assertThat(JsonImage.of("data:image/png;base64,$text")).isEqualTo(JsonImage.Broken)
        assertThat(JsonImage.of("data:image/png;base64,!!!not base64!!!")).isEqualTo(JsonImage.Broken)
        assertThat(JsonImage.of("data:image/png,raw")).isEqualTo(JsonImage.Broken)
        assertThat(JsonImage.of(text)).isEqualTo(JsonImage.Broken)
    }

    @Test fun aPictureOverTheLimitIsBroken() {
        val big = png + ByteArray(JsonImage.MAX_BYTES)
        assertThat(JsonImage.of(Base64.getEncoder().encodeToString(big))).isEqualTo(JsonImage.Broken)
    }

    @Test fun wordsAndEmptyFieldsAreNoPicture() {
        assertThat(JsonImage.of("")).isNull()
        assertThat(JsonImage.of("a photo of soup")).isNull()
        assertThat(JsonImage.of("/images/soup.html")).isNull()
        assertThat(JsonImage.of(null)).isNull()
    }

    @Test fun picturesAreKnownByTheirBytes() {
        assertThat(ImageType.of(png)).isEqualTo(ImageType.PNG)
        assertThat(ImageType.of(jpeg)).isEqualTo(ImageType.JPEG)
        assertThat(ImageType.of(webp)).isEqualTo(ImageType.WEBP)
        assertThat(ImageType.of("GIF89a....".encodeToByteArray())).isNull()
        assertThat(ImageType.of(ByteArray(2))).isNull()
    }

    @Test fun aMixedBulkFileSaysWhichNeedAReview() {
        val broken = Base64.getEncoder().encodeToString(ByteArray(400) { 1 })
        val text = "[" + listOf(
            recipe("Clean"),
            recipe("No servings", servings = ""),
            recipe("Flour with no amount", ingredients = "\"flour\", \"salt, to taste\", \"a pinch of nutmeg\", \"parsley (optional)\""),
            """{"@type":"Recipe","name":"No steps","recipeYield":"2","recipeIngredient":["1 egg"]}""",
            recipe("Broken picture", "data:image/jpeg;base64,$broken"),
        ).joinToString(",") + "]"
        val items = RecipeJson.items(text)
        assertThat(items.map { it.draft.title }).containsExactly("Clean", "No servings", "Flour with no amount", "No steps", "Broken picture").inOrder()
        val checks = items.map { DraftChecks.check(it.draft) }
        assertThat(checks[0].needs).isEmpty()
        assertThat(checks[1].needs).containsExactly(ReviewNeed.NO_SERVINGS)
        assertThat(checks[2].needs).containsExactly(ReviewNeed.NO_AMOUNT)
        assertThat(checks[2].noAmount).isEqualTo(1)
        assertThat(checks[3].needs).containsExactly(ReviewNeed.INCOMPLETE)
        // The picture is the data layer's check; the recipe itself is fine.
        assertThat(checks[4].needs).isEmpty()
        assertThat(items[4].image).isEqualTo(JsonImage.Broken)
    }

    @Test fun aFileCanHoldMoreThanAPaste() {
        val padding = " ".repeat(RecipeJson.MAX_CHARS)
        val text = recipe("Rice") + padding
        assertThat(RecipeJson.items(text)).isEmpty()
        assertThat(RecipeJson.items(text, RecipeJson.MAX_FILE_CHARS)).hasSize(1)
    }

    @Test fun aDraftWithoutTitleIsIncomplete() {
        val draft = RecipeDraft(ingredients = listOf(DraftIngredient("1 egg")), steps = listOf(DraftStep("Boil.")), servings = 1.0)
        assertThat(DraftChecks.check(draft).needs).containsExactly(ReviewNeed.INCOMPLETE)
    }
}
