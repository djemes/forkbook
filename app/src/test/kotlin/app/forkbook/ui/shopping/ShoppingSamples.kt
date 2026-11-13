package app.forkbook.ui.shopping

import app.forkbook.core.domain.shopping.ShoppingParts
import app.forkbook.core.domain.shopping.ShoppingParts.withParts
import app.forkbook.core.domain.shopping.ShoppingRows
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.ShoppingItem
import app.forkbook.core.model.ShoppingView
import app.forkbook.core.model.UnitSystem

/**
 * Made-up recipes on one list (Phase 8.17), the owner's case: garlic in five, lemon in four with juice and zest, olive
 * oil in four, red onion and turmeric twice. Shared by the list's tests and screenshots.
 */
object ShoppingSamples {

    private var position = 0L

    /** A recipe line as the list stores it, at [scale]. */
    fun line(text: String, recipe: String, scale: Double = 1.0, checked: Boolean = false): ShoppingItem {
        val id = "${recipe.lowercase().replace(' ', '-')}-${++position}"
        return ShoppingItem(id, text, scale = scale, recipeId = recipe.lowercase(), recipeTitle = recipe, checked = checked, position = position)
            .withParts(ShoppingParts.of(Ingredient(id, text)))
    }

    fun typed(text: String, checked: Boolean = false): ShoppingItem {
        val id = "typed-${++position}"
        return ShoppingItem(id, text, checked = checked, position = position).withParts(ShoppingParts.of(text))
    }

    val items: List<ShoppingItem> = listOf(
        line("4 cloves garlic, minced", "Shawarma"),
        line("3 tbsp lemon juice", "Shawarma"),
        line("2 tbsp olive oil", "Shawarma"),
        line("1 tsp ground turmeric", "Shawarma"),
        line("1 red onion, sliced", "Shawarma"),
        line("600 g chicken thighs", "Shawarma"),
        line("2 cloves garlic, grated", "Tzatziki"),
        line("1 tbsp lemon juice", "Tzatziki"),
        line("1 tbsp olive oil", "Tzatziki"),
        line("500 g Greek yogurt", "Tzatziki"),
        line("1 cucumber", "Tzatziki"),
        line("3 cloves garlic", "Lentil soup"),
        line("zest of 1 lemon", "Lentil soup"),
        line("¼ cup olive oil", "Lentil soup"),
        line("½ tsp ground turmeric", "Lentil soup"),
        line("½ red onion, diced", "Lentil soup"),
        line("200 g red lentils", "Lentil soup"),
        line("2 cloves garlic", "Garlic bread"),
        line("1 baguette", "Garlic bread", checked = true),
        line("4 cloves garlic", "Roast potatoes"),
        line("1 lemon, cut into wedges", "Roast potatoes"),
        line("2 tbsp olive oil", "Roast potatoes"),
        line("1 tsp salt", "Roast potatoes"),
        typed("Paper towels"),
        typed("Coffee", checked = true),
    )

    fun state(view: ShoppingView = ShoppingView.BY_AISLE, collapsed: List<String> = emptyList(), selection: Set<String> = emptySet(), cartCollapsed: Boolean = false) =
        ShoppingUiState(
            loaded = true,
            list = ShoppingRows.list(items, ShoppingRows.Options(view, UnitSystem.US, collapsed = collapsed)),
            selection = selection,
            view = view,
            cartCollapsed = cartCollapsed,
        )
}
