package app.forkbook.core.domain.taste

import app.forkbook.core.domain.ask.AskRanking
import app.forkbook.core.model.Equipment
import app.forkbook.core.model.FoodGroup
import app.forkbook.core.model.RecipeGroups

/** An ingredient line as stored: its parsed name and its own words. */
data class IngredientText(val name: String, val original: String = name, val optional: Boolean = false)

/** What planning needs to know about a recipe beyond its numbers, read from its words. Never stored: better lists in an update read every recipe again. */
data class RecipeTraits(
    val lines: List<FoodLine>,
    val groups: RecipeGroups,
    /** What it's mostly about, for variety: salmon pasta is a fish recipe. Null when nothing says. */
    val main: FoodGroup?,
    /** Its ingredients' words, without everyday ones, to tell which recipes share a shopping list. */
    val words: Set<String>,
    val needs: Set<Equipment>,
) {
    companion object {
        /** In the order they name a recipe when it has several. Milk, flour and nuts never do. */
        private val MAINS = listOf(
            FoodGroup.FISH, FoodGroup.SHELLFISH, FoodGroup.POULTRY, FoodGroup.BEEF, FoodGroup.LAMB, FoodGroup.PORK, FoodGroup.OTHER_MEAT,
            FoodGroup.SOY, FoodGroup.BEANS, FoodGroup.EGGS,
        )

        fun of(title: String, ingredients: List<IngredientText>, steps: List<String>, groups: RecipeGroups): RecipeTraits {
            val lines = ingredients.map { FoodReader.read(it.name, it.original, it.optional) }
            val named = FoodReader.read(title).mainGroups
            val held = lines.flatMapTo(HashSet()) { it.mainGroups }
            return RecipeTraits(
                lines = lines,
                groups = groups,
                main = MAINS.firstOrNull { it in named } ?: MAINS.firstOrNull { it in held },
                words = AskRanking.shoppingWords(ingredients.map { it.name }),
                needs = EquipmentWords.needed(title, steps),
            )
        }
    }
}
