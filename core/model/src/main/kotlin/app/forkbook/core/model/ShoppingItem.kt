package app.forkbook.core.model

import kotlinx.serialization.Serializable

/**
 * One contribution to the shopping list (SHOP-1, SHOP-2): one recipe line, or one item typed by hand. [text] is the
 * recipe's line as written (CLAUDE.md rule 13); [scale] is applied only when it's shown, with [grams] for counted
 * fractions. Typed and edited items have scale 1.
 *
 * Format 2 (Phase 8.17): what to buy, in parts, at the recipe's own servings: [name] (canonical, lowercase), the amount
 * and [unit] (null for a count), the [aisle] the recipe gave, and [forName], the ingredient when it isn't what's bought
 * ("lemon juice" for lemons). The list merges contributions into rows when it's shown; nothing merged is stored. A
 * null [name] (typed before 8.17) is read from [text] by the rules.
 */
data class ShoppingItem(
    val id: String,
    val text: String,
    val scale: Double = 1.0,
    val grams: Double? = null,
    val recipeId: String? = null,
    /** The recipe's title when it was added, so its chip keeps its name after the recipe is deleted. */
    val recipeTitle: String? = null,
    val checked: Boolean = false,
    val position: Long = 0,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val name: String? = null,
    val quantity: Double? = null,
    val quantityMax: Double? = null,
    val unit: MeasureUnit? = null,
    val aisle: Aisle? = null,
    /** The amount was worked out, not stated ("3 tbsp lemon juice" is about 1½ lemons). */
    val estimate: Boolean = false,
    val forName: String? = null,
    /** The planned cook it was added for (PLAN-7). */
    val cookId: String? = null,
) {
    val fromRecipe: Boolean get() = recipeTitle != null
}

/**
 * What the user said about two names on the list (Phase 8.17): Merge joins [key]'s rows into [mergeInto]'s, and Split
 * keeps a name's contributions [apart] instead of adding them up. Keys are [Aisles.key][app.forkbook.core.domain]'s.
 */
@Serializable
data class ShoppingNameRule(val key: String, val mergeInto: String? = null, val apart: Boolean = false)

/**
 * Where a shop keeps something, in the order a trip usually goes (the shopping list's By aisle view). Stored by name, so
 * never rename an entry; the order isn't stored. [HOUSEHOLD] (Phase 8.17): paper towels, foil, soap.
 */
@Serializable
enum class Aisle { PRODUCE, MEAT_FISH, DAIRY_EGGS, BAKERY, PANTRY, SPICES, FROZEN, DRINKS, HOUSEHOLD, OTHER }

/**
 * How the shopping list is organized; the last choice is kept in settings. Since Phase 8.17 the list offers
 * [BY_AISLE] and [A_TO_Z]; the other two are kept so older settings still read, and show as By aisle.
 */
enum class ShoppingView {
    BY_RECIPE,
    BY_AISLE,
    A_TO_Z,
    ORDER_ADDED,
    ;

    /** What the list shows for this choice. */
    val shown: ShoppingView get() = if (this == A_TO_Z) A_TO_Z else BY_AISLE

    companion object {
        val OFFERED = listOf(BY_AISLE, A_TO_Z)
    }
}

/** Settings › Cooking › Pantry staples (Phase 8.17): off, hidden from what starts ticked, or in a "Probably have" section. */
enum class PantryMode { OFF, HIDE, COLLAPSE }
