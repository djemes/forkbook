package app.forkbook.core.domain.taste

import app.forkbook.core.domain.PhraseBook
import app.forkbook.core.model.CuisineGroup
import app.forkbook.core.model.FoodGroup

/** What two focuses go by when a recipe's numbers can't say (PLAN-15): the ingredients themselves. Both answer 0 to 1. */
internal object FocusWords {
    private val FIBER = book(
        "oat", "rolled oat", "oatmeal", "brown rice", "wild rice", "quinoa", "barley", "farro", "bulgur", "whole wheat", "rye", "pea", "broccoli", "brussels sprout",
        "kale", "spinach", "artichoke", "carrot", "sweet potato", "avocado", "chia", "chia seed", "flaxseed", "almond", "raspberry", "blackberry", "pear", "apple", "berry",
        "collard green", "okra", "popcorn", "edamame",
        "aveia", "arroz integral", "cevada", "trigo para quibe", "farinha integral", "centeio", "ervilha", "brocolis", "couve", "espinafre", "alcachofra", "cenoura",
        "batata doce", "abacate", "linhaca", "amendoa", "framboesa", "amora", "pera", "maca", "quiabo",
    )
    private val MEDITERRANEAN = book(
        "olive oil", "olive", "tomato", "garlic", "lemon", "eggplant", "zucchini", "bell pepper", "spinach", "feta", "oregano",
        "basil", "parsley", "whole wheat", "bulgur", "farro",
        "couscous", "walnut", "almond", "artichoke", "cucumber", "yogurt", "red onion", "fennel", "caper", "arugula",
        "azeite", "azeitona", "tomate", "alho", "limao", "berinjela", "abobrinha", "pimentao", "espinafre", "manjericao", "salsinha", "noz", "nozes", "alcachofra", "pepino",
        "alcaparra", "rucula",
    )
    private val CUISINES = setOf(CuisineGroup.MEDITERRANEAN, CuisineGroup.ITALIAN, CuisineGroup.SPANISH, CuisineGroup.PORTUGUESE, CuisineGroup.MIDDLE_EASTERN)
    private val AGAINST = setOf(FoodGroup.BEEF, FoodGroup.PORK, FoodGroup.LAMB, FoodGroup.OTHER_MEAT)

    /** Beans count double: they hold the most. */
    fun fiber(lines: List<FoodLine>): Double = (lines.count { it has FIBER } + 2 * lines.count { FoodGroup.BEANS in it.mainGroups }) / MUCH_FIBER

    /** Plants, olive oil, beans and fish, and not much meat or butter. */
    fun mediterranean(traits: RecipeTraits): Double {
        val lines = traits.lines
        val good = lines.count { it has MEDITERRANEAN } + 2 * lines.count { line -> line.mainGroups.any { it == FoodGroup.FISH || it == FoodGroup.BEANS } }
        val less = lines.count { line -> line.mainGroups.any { it in AGAINST } || line.name.contains("butter", ignoreCase = true) && FoodGroup.MILK in line.groups }
        return (good - less) / MUCH_MEDITERRANEAN + if (traits.groups.cuisine in CUISINES) CUISINE else 0.0
    }

    private infix fun FoodLine.has(book: PhraseBook<Unit>): Boolean {
        var found = false
        book.scan(PhraseBook.words(name)) { _, _, _ -> found = true }
        return found
    }

    private fun book(vararg words: String) = PhraseBook(listOf(words.toList() to listOf(Unit)))

    private const val MUCH_FIBER = 5.0
    private const val MUCH_MEDITERRANEAN = 7.0
    private const val CUISINE = 0.3
}
