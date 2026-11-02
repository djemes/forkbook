package app.forkbook.core.importer

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CookbookSegmenterTest {

    private fun resource(name: String) = checkNotNull(javaClass.getResource("/cookbook/$name")).readText()

    /** The book `tools/fixtures/cookbook_fixture.py` lays out: pages split by a form feed, numbered from 1. */
    private fun book(): List<BookPage> = resource("weeknight_kitchen.txt").trimEnd().split('\u000C').mapIndexed { i, text -> BookPage(i + 1, text) }

    /** Phase 5 acceptance: a 20-recipe text PDF gives a correct checklist with at least 18 of 20 found by rules alone. */
    @Test fun findsTheBooksRecipesByRules() {
        val expected = resource("weeknight_kitchen_titles.txt").lines().filter { it.isNotBlank() }
        val found = CookbookSegmenter.split(book())
        val right = found.filter { it.sure && it.title in expected }.map { it.title }
        assertThat(expected).hasSize(20)
        assertThat(right.size).isAtLeast(18)
        assertThat(found.map { it.title }).containsExactlyElementsIn(expected).inOrder()
        // Nothing that isn't a recipe is ticked: the contents, the chapter openers and the index.
        assertThat(found.filter { it.sure }.map { it.title }).containsNoneOf("Contents", "Index", "Soups", "Mains")
        found.filter { it.sure }.forEach { recipe ->
            assertThat(TextRecipe.read(recipe.text, recipe.title)).isNotNull()
        }
    }

    @Test fun eachRecipeKeepsItsOwnLinesAndPages() {
        val found = CookbookSegmenter.split(book()).associateBy { it.title }
        val soup = checkNotNull(found["Roasted Tomato Soup"])
        assertThat(soup.firstPage).isEqualTo(4)
        assertThat(soup.lastPage).isEqualTo(4)
        val read = checkNotNull(TextRecipe.read(soup.text, soup.title))
        assertThat(read.servings).isEqualTo(4.0)
        assertThat(read.prepMin).isEqualTo(15)
        assertThat(read.cookMin).isEqualTo(50)
        assertThat(read.ingredients.map { it.text }).contains("1 kg ripe tomatoes, halved")
        // Wrapped lines are joined, so a step is one step.
        assertThat(read.steps.first().text).startsWith("Heat the oven to 200°C.")
        assertThat(read.steps.first().text).endsWith("until soft and a little charred.")
        assertThat(read.steps).hasSize(3)
        // Running headers and page numbers are gone.
        assertThat(soup.text).doesNotContain("WEEKNIGHT")
        assertThat(soup.text.lines()).doesNotContain("4")
    }

    @Test fun aRecipeRunsOnToTheNextPage() {
        val found = CookbookSegmenter.split(book()).associateBy { it.title }
        val soup = checkNotNull(found["Chicken Noodle Soup"])
        assertThat(soup.firstPage).isEqualTo(6)
        assertThat(soup.lastPage).isEqualTo(7)
        assertThat(checkNotNull(TextRecipe.read(soup.text, soup.title)).steps).hasSize(5)
    }

    @Test fun twoRecipesOnOnePageAreTwo() {
        val found = CookbookSegmenter.split(book()).associateBy { it.title }
        assertThat(found.keys).containsAtLeast("Sopa de Feijão Preto", "Leek and Potato Soup")
        assertThat(checkNotNull(found["Sopa de Feijão Preto"]).text).doesNotContain("leeks")
        assertThat(checkNotNull(found["Leek and Potato Soup"]).firstPage).isEqualTo(8)
    }

    @Test fun groupsOfIngredientsStayInOneRecipe() {
        val found = CookbookSegmenter.split(book())
        assertThat(found.map { it.title }).containsNoneOf("For the salsa", "For the dressing", "To serve")
        val tacos = checkNotNull(found.firstOrNull { it.title == "Black Bean Tacos" })
        assertThat(checkNotNull(TextRecipe.read(tacos.text, tacos.title)).ingredients.map { it.text }).contains("8 small corn tortillas")
    }

    @Test fun aChapterNoteAfterARecipeIsntPartOfIt() {
        val found = CookbookSegmenter.split(book()).associateBy { it.title }
        val last = checkNotNull(found["Leek and Potato Soup"])
        assertThat(last.text).doesNotContain("chapter")
        assertThat(checkNotNull(found["Pão de Queijo"]).text).doesNotContain("Index")
    }

    @Test fun pastedTextWithTwoRecipes() {
        val text = """
            Pancakes
            Serves 2
            200 g flour
            2 eggs
            300 ml milk
            Whisk everything together and rest for 10 minutes.
            Fry ladlefuls in a hot buttered pan until golden on both sides.

            Easy Guacamole
            2 ripe avocados
            1 lime, juiced
            1/2 red onion, chopped
            Mash the avocados with the lime and stir in the onion. Season well.
        """.trimIndent()
        val found = CookbookSegmenter.split(text)
        assertThat(found.map { it.title }).containsExactly("Pancakes", "Easy Guacamole").inOrder()
        // Recipes, both, though the rules can't read the second's one-line method: an AI can.
        assertThat(found.all { it.sure }).isTrue()
        assertThat(found.all { it.firstPage == null }).isTrue()
        assertThat(found[0].text).doesNotContain("avocado")
    }

    @Test fun oneRecipeIsOne() {
        val text = "Lentil soup\nServes 4\nIngredients\n1 cup lentils\n2 carrots\nMethod\n1. Rinse the lentils.\n2. Simmer for 25 minutes."
        val found = CookbookSegmenter.split(text)
        assertThat(found).hasSize(1)
        assertThat(found[0].title).isEqualTo("Lentil soup")
        assertThat(found[0].sure).isTrue()
    }

    @Test fun textWithNoRecipeFindsNothing() {
        assertThat(CookbookSegmenter.split("A short history of bread.\nPeople have baked for thousands of years.")).isEmpty()
        assertThat(CookbookSegmenter.split(emptyList())).isEmpty()
        assertThat(CookbookSegmenter.split(listOf(BookPage(1, ""), BookPage(2, "  ")))).isEmpty()
    }

    /** Lines a book repeats at a page's edge are headers only when they're nothing else: never a yield or a step. */
    @Test fun repeatedStepsAndYieldsArentHeaders() {
        fun recipe(title: String) = "$title\nServes 4\nIngredients\n200 g flour\n2 eggs\nMethod\n1. Mix everything.\n2. Bake for 20 minutes."
        val pages = listOf("Lemon Cake", "Pea Soup", "Fish Pie").mapIndexed { i, title -> BookPage(i + 1, recipe(title)) }
        val found = CookbookSegmenter.split(pages)
        assertThat(found.map { it.title }).containsExactly("Lemon Cake", "Pea Soup", "Fish Pie").inOrder()
        assertThat(found.all { it.sure && it.text.contains("Serves 4") && it.text.contains("2. Bake") }).isTrue()
    }

    /** Text recognition reads a contents page's page numbers as a column of their own: that's no recipe. */
    @Test fun aContentsPagesNumberColumnIsntARecipe() {
        val contents = "Contents\nRoasted Tomato Soup\nRed Lentil Soup\nPão de Queijo\n11\n16\n19\n4"
        val chapter = "Soups\nThe recipes in this chapter are the ones we come back to every week, with what is in the cupboard."
        assertThat(CookbookSegmenter.split(listOf(BookPage(2, contents), BookPage(3, chapter)))).isEmpty()
    }

    @Test fun anIngredientsBlockWithNoTitleAboveIsUnsure() {
        val text = "2 cups flour\n1 tsp salt\n1 cup water\nMix and knead for ten minutes, then rest the dough."
        val found = CookbookSegmenter.split(text)
        assertThat(found).hasSize(1)
        assertThat(found[0].sure).isFalse()
    }
}
