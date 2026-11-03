package app.forkbook.core.importer

import app.forkbook.core.model.NutrientKey
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RecipePageTest {

    private fun page(ldJson: String) = """<html><head><title>Page</title>
        <meta property="og:site_name" content="Kitchen"><meta property="og:image" content="https://example.com/og.jpg">
        <script type="application/ld+json">$ldJson</script></head><body></body></html>"""

    private fun draft(ldJson: String) = RecipePage.read(page(ldJson), "https://example.com/soup").draft!!

    private val full = """{"@context":"https://schema.org","@type":"Recipe","name":"Soup &amp; bread","description":"<p>Good.</p>",
        "image":["https://example.com/a.jpg"],"author":{"@type":"Person","name":"Ana"},"recipeYield":["4","4 servings"],
        "prepTime":"PT15M","cookTime":"PT1H","totalTime":"P0DT1H15M","recipeCuisine":["Italian"],"recipeCategory":["Soup","Main course"],"keywords":"soup, easy",
        "recipeIngredient":["1 cup&nbsp;flour","2 eggs"],
        "recipeInstructions":[{"@type":"HowToStep","text":"Mix."},{"@type":"HowToStep","name":"Bake","text":"Bake it."}],
        "nutrition":{"@type":"NutritionInformation","calories":"230 calories","proteinContent":"12 g","sodiumContent":"450 mg"}}"""

    @Test fun readsEveryField() {
        val d = draft(full)
        assertThat(d.title).isEqualTo("Soup & bread")
        assertThat(d.description).isEqualTo("Good.")
        assertThat(d.servings).isEqualTo(4.0)
        assertThat(d.yieldText).isNull()
        assertThat(d.prepMin).isEqualTo(15)
        assertThat(d.cookMin).isEqualTo(60)
        assertThat(d.totalMin).isEqualTo(75)
        assertThat(d.cuisine).isEqualTo("Italian")
        assertThat(d.keywords).containsExactly("soup", "easy").inOrder()
        assertThat(d.categories).containsExactly("Soup", "Main course").inOrder()
        assertThat(d.ingredients.map { it.text }).containsExactly("1 cup flour", "2 eggs").inOrder()
        assertThat(d.steps.map { it.text }).containsExactly("Mix.", "Bake it.").inOrder()
        assertThat(d.imageUrl).isEqualTo("https://example.com/a.jpg")
        assertThat(d.author).isEqualTo("Ana")
        assertThat(d.siteName).isEqualTo("Kitchen")
        assertThat(d.sourceUrl).isEqualTo("https://example.com/soup")
    }

    @Test fun statedNutritionKeepsTheSourcesNumbers() {
        val json = draft(full).statedNutritionJson!!
        assertThat(json).contains("\"${NutrientKey.ENERGY_KCAL.name}\":230")
        assertThat(json).contains("\"${NutrientKey.PROTEIN_G.name}\":12")
        assertThat(json).contains("\"${NutrientKey.SODIUM_MG.name}\":450")
    }

    @Test fun findsARecipeInsideAGraph() {
        val d = draft(
            """{"@graph":[{"@type":"WebPage","name":"Page"},
            {"@type":["Recipe","NewsArticle"],"name":"Stew","recipeIngredient":["1 a","2 b"],"recipeInstructions":"Cook."}]}""",
        )
        assertThat(d.title).isEqualTo("Stew")
    }

    @Test fun takesTheRecipeWithTheMostIngredients() {
        val d = draft(
            """[{"@type":"Recipe","name":"Teaser","recipeIngredient":["1 a"]},
            {"@type":"Recipe","name":"Main","recipeIngredient":["1 a","2 b","3 c"],"recipeInstructions":"Cook."}]""",
        )
        assertThat(d.title).isEqualTo("Main")
    }

    @Test fun sectionsKeepTheirHeadings() {
        val d = draft(
            """{"@type":"Recipe","name":"Cake","recipeIngredient":["1 a","2 b"],"recipeInstructions":[
            {"@type":"HowToSection","name":"Batter","itemListElement":[{"@type":"HowToStep","text":"Mix."}]},
            {"@type":"HowToSection","name":"Icing","itemListElement":[{"@type":"HowToStep","text":"Whip."}]}]}""",
        )
        assertThat(d.steps.map { it.section to it.text }).containsExactly("Batter" to "Mix.", "Icing" to "Whip.").inOrder()
    }

    @Test fun stepsWrittenAsOneBlockAreSplit() {
        val d = draft("""{"@type":"Recipe","name":"Cake","recipeIngredient":["1 a","2 b"],"recipeInstructions":"Mix it.\nBake it.<br/>Cool it."}""")
        assertThat(d.steps.map { it.text }).containsExactly("Mix it.", "Bake it.", "Cool it.").inOrder()
    }

    @Test fun zeroTimesMeanNotGiven() {
        val d = draft("""{"@type":"Recipe","name":"Cake","prepTime":"PT0M","cookTime":"PT90M","recipeIngredient":["1 a","2 b"],"recipeInstructions":"Mix."}""")
        assertThat(d.prepMin).isNull()
        assertThat(d.cookMin).isEqualTo(90)
    }

    @Test fun aYieldThatIsntServingsKeepsItsWords() {
        val d = draft("""{"@type":"Recipe","name":"Cookies","recipeYield":"Makes 24 cookies","recipeIngredient":["1 a","2 b"],"recipeInstructions":"Mix."}""")
        assertThat(d.servings).isEqualTo(24.0)
        assertThat(d.yieldText).isEqualTo("24 cookies")
    }

    @Test fun brokenJsonDoesntStopThePage() {
        val html = """<html><head><script type="application/ld+json">{ nope</script>
            <script type="application/ld+json">{"@type":"Recipe","name":"Soup","recipeIngredient":["1 a","2 b"],"recipeInstructions":"Mix."}</script></head></html>"""
        assertThat(RecipePage.read(html, "https://example.com/").draft!!.title).isEqualTo("Soup")
    }

    @Test fun readsMicrodata() {
        val html = """<html><body><div itemscope itemtype="https://schema.org/Recipe"><h1 itemprop="name">Pie</h1>
            <span itemprop="recipeYield">6 servings</span><meta itemprop="cookTime" content="PT45M">
            <ul><li itemprop="recipeIngredient">1 cup sugar</li><li itemprop="recipeIngredient">2 apples</li></ul>
            <div itemprop="recipeInstructions"><p>Slice.</p><p>Bake.</p></div></div></body></html>"""
        val d = RecipePage.read(html, "https://example.com/pie").draft!!
        assertThat(d.title).isEqualTo("Pie")
        assertThat(d.servings).isEqualTo(6.0)
        assertThat(d.cookMin).isEqualTo(45)
        assertThat(d.ingredients).hasSize(2)
        assertThat(d.steps.map { it.text }).containsExactly("Slice.", "Bake.").inOrder()
    }

    @Test fun aPageWithNoDataIsReadByItsHeadings() {
        val html = """<html><head><title>Lemon cake</title></head><body><main><h2>Ingredients</h2><ul><li>1 cup flour</li><li>2 eggs</li></ul>
            <h2>Method</h2><p>Mix everything in a large bowl.</p><p>Bake until golden.</p></main></body></html>"""
        val d = RecipePage.read(html, "https://example.com/cake").draft!!
        assertThat(d.title).isEqualTo("Lemon cake")
        assertThat(d.ingredients).hasSize(2)
        assertThat(d.steps).hasSize(2)
    }

    @Test fun aPageWithNoRecipeHasNoDraftButKeepsItsText() {
        val page = RecipePage.read("""<html><head><title>News</title></head><body><main><p>Nothing to cook here.</p></main></body></html>""", "https://example.com/")
        assertThat(page.draft).isNull()
        assertThat(page.mainText).contains("Nothing to cook here.")
    }

    @Test fun thePreviewIsRead() {
        val page = RecipePage.read(
            """<html><head><meta property="og:title" content="Ana on Instagram"><meta property="og:description" content="1 cup flour"></head></html>""",
            "https://instagram.com/p/x",
        )
        assertThat(page.previewTitle).isEqualTo("Ana on Instagram")
        assertThat(page.previewText).isEqualTo("1 cup flour")
    }
}

class TextRecipeTest {

    @Test fun readsHeadings() {
        val d = TextRecipe.read(
            """
            Lentil soup
            Serves 4
            Ingredients:
            - 1 cup lentils
            - 2 carrots
            Method:
            1. Rinse the lentils.
            2. Simmer for 25 minutes.
            Notes: freezes well
            """.trimIndent(),
        )!!
        assertThat(d.title).isEqualTo("Lentil soup")
        assertThat(d.servings).isEqualTo(4.0)
        assertThat(d.ingredients.map { it.text }).containsExactly("1 cup lentils", "2 carrots").inOrder()
        assertThat(d.steps.map { it.text }).containsExactly("Rinse the lentils.", "Simmer for 25 minutes.").inOrder()
    }

    @Test fun readsPortuguese() {
        val d = TextRecipe.read("Bolo\nIngredientes\n2 xícaras de farinha\n3 ovos\nModo de preparo\nMisture tudo.\nAsse por 40 minutos.", null)!!
        assertThat(d.title).isEqualTo("Bolo")
        assertThat(d.ingredients).hasSize(2)
        assertThat(d.steps).hasSize(2)
    }

    @Test fun readsACaptionWithNoHeadings() {
        val caption = "Easy pasta 🍝\n200 g spaghetti\n2 cloves garlic\n50 g butter\n1. Boil the pasta.\n2. Melt the butter with the garlic.\n#pasta #dinner"
        val d = TextRecipe.read(caption, "Easy pasta")!!
        assertThat(d.ingredients).hasSize(3)
        assertThat(d.steps).hasSize(2)
    }

    @Test fun aHeadnoteWithAnAmountInItIsntAnIngredient() {
        val text = "Lentil soup\nA soup that is ready in half an hour.\nServes 4\n1 onion, chopped\n200 g red lentils\nSimmer everything for 20 minutes, then season."
        val d = TextRecipe.read(text)!!
        assertThat(d.ingredients.map { it.text }).containsExactly("1 onion, chopped", "200 g red lentils").inOrder()
        assertThat(d.steps).hasSize(1)
    }

    @Test fun aCaptionWithoutARecipeIsNull() {
        assertThat(TextRecipe.read("Best pasta ever! Recipe on my blog https://example.com/pasta #yum")).isNull()
        assertThat(TextRecipe.read("")).isNull()
    }

    @Test fun onlyIngredientsIsntARecipe() {
        assertThat(TextRecipe.read("Ingredients\n1 cup flour\n2 eggs")).isNull()
    }
}

class TextLinksTest {
    @Test fun findsLinksAndTrimsPunctuation() {
        assertThat(TextLinks.find("See https://a.com/x, and http://b.com.")).containsExactly("https://a.com/x", "http://b.com").inOrder()
        assertThat(TextLinks.find("ftp://a.com and nothing")).isEmpty()
    }

    @Test fun aLinkWithWordsAroundIt() {
        assertThat(TextLinks.onlyLink("Look at this https://a.com/x")).isEqualTo("https://a.com/x")
        assertThat(TextLinks.onlyLink("two https://a.com https://b.com")).isNull()
    }
}

class FieldReadersTest {
    @Test fun isoDurations() {
        assertThat(IsoDuration.minutes("PT1H30M")).isEqualTo(90)
        assertThat(IsoDuration.minutes("P0DT0H45M")).isEqualTo(45)
        assertThat(IsoDuration.minutes("PT1.5H")).isEqualTo(90)
        assertThat(IsoDuration.minutes("P1D")).isEqualTo(1440)
        assertThat(IsoDuration.minutes("PT0S")).isNull()
        assertThat(IsoDuration.minutes("20 minutes")).isNull()
        assertThat(IsoDuration.minutes(null)).isNull()
    }

    @Test fun yields() {
        assertThat(RecipeYield.read(listOf("Serves 4-6"))).isEqualTo(4.0 to null)
        assertThat(RecipeYield.read(listOf("1 loaf"))).isEqualTo(1.0 to "1 loaf")
        assertThat(RecipeYield.read(emptyList())).isEqualTo(null to null)
    }

    @Test fun textCleaning() {
        assertThat(TextCleaner.line("&lt;b&gt;Salt&lt;/b&gt; &amp;amp; pepper")).isEqualTo("Salt & pepper")
    }
}
