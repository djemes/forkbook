package app.forkbook.core.domain.shopping

import app.forkbook.core.domain.ask.AskWords
import app.forkbook.core.model.Aisle
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.MatchStatus
import app.forkbook.core.model.ShoppingItem
import app.forkbook.core.model.ShoppingView
import java.text.Collator
import java.util.Locale

/** What a group of the shopping list is headed by; flat views have one group with no heading. */
sealed interface ShoppingHeading {
    /** A recipe's title as it was when added. */
    data class Recipe(val title: String) : ShoppingHeading

    /** Items typed by hand. */
    data object Typed : ShoppingHeading

    data class InAisle(val aisle: Aisle) : ShoppingHeading
}

/** One group of the list, under [heading] (null in A to Z and Order added). [key] is stable for the list's keys. */
data class ShoppingGroup(val key: String, val heading: ShoppingHeading?, val items: List<ShoppingItem>)

/** The shopping list's rules (SHOP-1, SHOP-2, SHOP-3's aisles): what starts ticked, and the four views. Pure, no Android. */
object Shopping {

    private val WATER = Regex("^(?:cold |hot |warm |boiling |ice |iced )?(?:water|agua|ice|gelo)(?: .*)?$")

    /**
     * "Salt, to taste", "a pinch of", "oil for frying", optional lines and plain water start unticked: most kitchens
     * have them.
     */
    fun startsTicked(ingredient: Ingredient): Boolean =
        !ingredient.notCounted && !ingredient.isOptional && ingredient.matchStatus != MatchStatus.NOT_COUNTED &&
            !WATER.matches(AskWords.fold(Aisles.foodName(ingredient.originalText)))

    /** How much a recipe's lines grow or shrink at [servings]; 1 when the recipe's own number is unknown or zero. */
    fun scale(servings: Double, recipeServings: Double): Double =
        if (recipeServings > 0 && servings > 0) servings / recipeServings else 1.0

    /** An item's aisle: where the user last moved this food, else the rules' guess. */
    fun aisleOf(item: ShoppingItem, remembered: Map<String, Aisle>): Aisle = remembered[Aisles.key(item.text)] ?: Aisles.guess(item.text)

    /**
     * The list in [view]. By recipe: each recipe where its first item was added, a recipe added twice stays one group,
     * and a deleted recipe's items keep its title. By aisle: aisles in a trip's usual order, items in the order added.
     * A to Z: by the food's name, not the amount ("2 onions" under O). Order added: oldest first.
     */
    fun groups(items: List<ShoppingItem>, view: ShoppingView = ShoppingView.BY_RECIPE, remembered: Map<String, Aisle> = emptyMap()): List<ShoppingGroup> {
        val added = items.sortedBy { it.position }
        if (added.isEmpty()) return emptyList()
        return when (view) {
            ShoppingView.BY_RECIPE -> added.groupBy { recipeKey(it) }.map { (key, group) -> ShoppingGroup(key, recipeHeading(group.first()), group) }
            ShoppingView.BY_AISLE -> added.groupBy { aisleOf(it, remembered) }.toSortedMap()
                .map { (aisle, group) -> ShoppingGroup("aisle:${aisle.name}", ShoppingHeading.InAisle(aisle), group) }
            ShoppingView.A_TO_Z -> listOf(ShoppingGroup("all", null, alphabetical(added)))
            ShoppingView.ORDER_ADDED -> listOf(ShoppingGroup("all", null, added))
        }
    }

    private fun alphabetical(items: List<ShoppingItem>): List<ShoppingItem> {
        val collator = Collator.getInstance(Locale.ROOT).apply { strength = Collator.PRIMARY }
        return items.sortedWith(compareBy(collator) { item: ShoppingItem -> Aisles.foodName(item.text) }.thenBy { it.position })
    }

    private fun recipeKey(item: ShoppingItem): String = when {
        item.recipeId != null -> "r:${item.recipeId}"
        item.recipeTitle != null -> "t:${item.recipeTitle}"
        else -> "typed"
    }

    private fun recipeHeading(item: ShoppingItem): ShoppingHeading = item.recipeTitle?.let { ShoppingHeading.Recipe(it) } ?: ShoppingHeading.Typed
}
