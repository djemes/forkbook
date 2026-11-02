package app.forkbook.ui.shopping

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import app.forkbook.core.domain.cooking.CookingLines
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.ShoppingItem
import app.forkbook.core.model.UnitSystem
import app.forkbook.ui.cooking.cookingLineText

/**
 * An item as the list shows it: the recipe's line at the servings it was added at, in the recipe's own units, as the
 * recipe page shows it (CK-8). The stored line never changes (CLAUDE.md rule 13).
 */
@Composable
fun shoppingText(item: ShoppingItem): String {
    if (item.scale == 1.0) return item.text
    val line = remember(item.text, item.scale, item.grams) {
        CookingLines.line(Ingredient(item.id, item.text, grams = item.grams), item.scale, UnitSystem.AS_WRITTEN)
    }
    return if (line.changed) cookingLineText(line).text else item.text
}
