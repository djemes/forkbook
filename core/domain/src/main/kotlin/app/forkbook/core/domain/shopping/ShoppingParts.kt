package app.forkbook.core.domain.shopping

import app.forkbook.core.domain.ingredient.IngredientSplitter
import app.forkbook.core.model.Aisle
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.IngredientParts
import app.forkbook.core.model.MeasureUnit
import app.forkbook.core.model.ShoppingItem

/**
 * What a shopping item asks to buy (Phase 8.17), at the servings it was added at: "lemon", 1.5, a count, worked out
 * from "3 tbsp lemon juice". [forName] is the ingredient when it isn't what's bought.
 */
data class BuyParts(
    val name: String,
    val quantity: Double? = null,
    val quantityMax: Double? = null,
    val unit: MeasureUnit? = null,
    val aisle: Aisle? = null,
    val estimate: Boolean = false,
    val forName: String? = null,
)

/** Reads what to buy from a recipe line or a typed item. Pure, no Android. */
object ShoppingParts {

    /** From a recipe line: its own parts when it has them (format 2), else the rules' reading of its text. */
    fun of(ingredient: Ingredient): BuyParts = of(ingredient.parts ?: IngredientSplitter.split(ingredient.originalText).toParts(), ingredient.originalText)

    /** From text typed on the list: "2 lemons", "paper towels". */
    fun of(text: String): BuyParts = of(IngredientSplitter.split(text).toParts(), text)

    /** What [item] buys: what was stored when it was added, or, for an item typed before 8.17, its text read again. */
    fun of(item: ShoppingItem): BuyParts = item.name?.let {
        BuyParts(it, item.quantity, item.quantityMax, item.unit, item.aisle, item.estimate, item.forName)
    } ?: of(item.text)

    private fun of(parts: IngredientParts, text: String): BuyParts {
        val name = parts.name?.trim()?.takeIf { it.isNotEmpty() } ?: Aisles.foodName(text).lowercase()
        val buy = parts.buy
        return if (buy != null) {
            // The aisle is the fruit's, not the juice's.
            BuyParts(buy.name, buy.quantity, null, buy.unit, Aisles.guess(buy.name, buy.unit).known(), buy.estimate, forName = name)
        } else {
            BuyParts(name, parts.quantity, parts.quantityMax, parts.unit, parts.aisle ?: Aisles.guess(name, parts.unit, parts.preparation).known())
        }
    }

    /** The item with [parts] stored, so the list reads them back without the rules. */
    fun ShoppingItem.withParts(parts: BuyParts): ShoppingItem = copy(
        name = parts.name,
        quantity = parts.quantity,
        quantityMax = parts.quantityMax,
        unit = parts.unit,
        aisle = parts.aisle,
        estimate = parts.estimate,
        forName = parts.forName,
    )

    private fun Aisle.known(): Aisle? = takeIf { it != Aisle.OTHER }
}
