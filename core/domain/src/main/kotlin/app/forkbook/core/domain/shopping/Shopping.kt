package app.forkbook.core.domain.shopping

import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.MatchStatus
import app.forkbook.core.model.ShoppingItem

/** A recipe's items, or the ones typed by hand ([title] null), in the order they were first added. */
data class ShoppingGroup(val recipeId: String?, val title: String?, val items: List<ShoppingItem>)

/** The shopping list's rules (SHOP-1, SHOP-2): what starts ticked, and how the list is grouped. Pure, no Android. */
object Shopping {

    /** "Salt, to taste", "a pinch of", "oil for frying" and optional lines start unticked: most kitchens have them. */
    fun startsTicked(ingredient: Ingredient): Boolean =
        !ingredient.notCounted && !ingredient.isOptional && ingredient.matchStatus != MatchStatus.NOT_COUNTED

    /** How much a recipe's lines grow or shrink at [servings]; 1 when the recipe's own number is unknown or zero. */
    fun scale(servings: Double, recipeServings: Double): Double =
        if (recipeServings > 0 && servings > 0) servings / recipeServings else 1.0

    /**
     * Grouped by recipe (SHOP-2), each group where its first item was added, items in the order added. A recipe added
     * twice stays one group. A deleted recipe's items keep their heading.
     */
    fun groups(items: List<ShoppingItem>): List<ShoppingGroup> =
        items.sortedBy { it.position }
            .groupBy { key(it) }
            .map { (_, group) -> ShoppingGroup(group.first().recipeId, group.first().recipeTitle, group) }

    private fun key(item: ShoppingItem): String = when {
        item.recipeId != null -> "r:${item.recipeId}"
        item.recipeTitle != null -> "t:${item.recipeTitle}"
        else -> ""
    }
}
