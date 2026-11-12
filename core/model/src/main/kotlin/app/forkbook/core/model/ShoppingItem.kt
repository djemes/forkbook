package app.forkbook.core.model

import kotlinx.serialization.Serializable

/**
 * One line on the shopping list (SHOP-1, SHOP-2). [text] is the recipe's line as written (CLAUDE.md rule 13); [scale]
 * is applied only when it's shown, with [grams] for counted fractions. Typed and edited items have scale 1.
 */
data class ShoppingItem(
    val id: String,
    val text: String,
    val scale: Double = 1.0,
    val grams: Double? = null,
    val recipeId: String? = null,
    /** The recipe's title when it was added, so the group keeps its heading after the recipe is deleted. */
    val recipeTitle: String? = null,
    val checked: Boolean = false,
    val position: Long = 0,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
) {
    val fromRecipe: Boolean get() = recipeTitle != null
}

/**
 * Where a shop keeps something, in the order a trip usually goes (the shopping list's By aisle view). Stored by name, so
 * never rename an entry; the order isn't stored. [HOUSEHOLD] (Phase 8.17): paper towels, foil, soap.
 */
@Serializable
enum class Aisle { PRODUCE, MEAT_FISH, DAIRY_EGGS, BAKERY, PANTRY, SPICES, FROZEN, DRINKS, HOUSEHOLD, OTHER }

/** How the shopping list is organized; the last choice is kept in settings. */
enum class ShoppingView { BY_RECIPE, BY_AISLE, A_TO_Z, ORDER_ADDED }
