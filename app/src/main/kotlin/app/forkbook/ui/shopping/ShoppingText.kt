package app.forkbook.ui.shopping

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import app.forkbook.R
import app.forkbook.core.domain.cooking.CookingLines
import app.forkbook.core.domain.ingredient.IngredientNames
import app.forkbook.core.domain.shopping.Aisles
import app.forkbook.core.domain.shopping.AmountPiece
import app.forkbook.core.domain.shopping.RowAmount
import app.forkbook.core.domain.shopping.ShoppingRow
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.ShoppingItem
import app.forkbook.core.model.UnitSystem
import app.forkbook.ui.cooking.cookingLineText
import app.forkbook.ui.cooking.withUnit
import app.forkbook.ui.format.Formats
import java.util.Locale

/**
 * An item as its recipe wrote it, at the servings it was added at, in the recipe's own units, as the recipe page shows
 * it (CK-8): the row's sheet and the Edit dialog. The stored line never changes (CLAUDE.md rule 13).
 */
@Composable
fun shoppingText(item: ShoppingItem): String {
    if (item.scale == 1.0) return item.text
    val line = remember(item.text, item.scale, item.grams) {
        CookingLines.line(Ingredient(item.id, item.text, grams = item.grams), item.scale, UnitSystem.AS_WRITTEN)
    }
    return if (line.changed) cookingLineText(line).text else item.text
}

/** The row's name as a list shows it: "Garlic". */
fun rowName(row: ShoppingRow, locale: Locale): String = row.name.replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }

/**
 * A row in words, in [res]'s language: what the list shows and what its export writes (Phase 8.17), so the two never
 * read differently.
 */
class ShoppingWords(private val res: Resources) {
    private val locale: Locale = res.configuration.locales[0]

    /** "Garlic · 15 cloves (about 2 heads)", or the name alone when nothing says how much. */
    fun row(row: ShoppingRow): String {
        val amount = amount(row.amount) ?: return rowName(row, locale)
        return res.getString(R.string.shopping_row, rowName(row, locale), amount)
    }

    /** The total: pieces side by side ("12 cloves + 1 tbsp"), with what's needed and how it's bought. Null when empty. */
    fun amount(amount: RowAmount): String? {
        if (amount.pieces.isEmpty()) return null
        var text = piece(amount.pieces.first())
        amount.pieces.drop(1).forEach { text = res.getString(R.string.shopping_amount_plus, text, piece(it)) }
        return amount.hint?.let { res.getString(R.string.shopping_with_hint, text, piece(it)) } ?: text
    }

    private fun piece(piece: AmountPiece): String {
        val low = Formats.kitchen(piece.number, locale)
        val number = piece.numberMax?.let { res.getString(R.string.cooking_amount_range, low, Formats.kitchen(it, locale)) } ?: low
        val withUnit = withUnit(res, number, (piece.numberMax ?: piece.number).value, piece.unit, null)
        return piece.need?.let { res.getString(R.string.shopping_you_need, withUnit, Formats.kitchen(it, locale)) } ?: withUnit
    }

    /** "for juice and zest": what a row is bought for, when that isn't itself. Null when it's bought as itself. */
    fun uses(row: ShoppingRow): String? {
        val words = row.uses.map { useWord(it, row.name) }.distinct()
        if (words.isEmpty()) return null
        return res.getString(R.string.shopping_for, join(words))
    }

    /** "juice, zest and peel": [words] as a list in a sentence. */
    fun join(words: List<String>): String {
        var list = words.lastOrNull() ?: return ""
        if (words.size > 1) {
            list = res.getString(R.string.shopping_two, words[words.size - 2], list)
            words.dropLast(2).reversed().forEach { list = res.getString(R.string.shopping_list_item, it, list) }
        }
        return list
    }
}

@Composable
private fun shoppingWords(): ShoppingWords {
    val res = LocalResources.current
    val locale = LocalConfiguration.current.locales[0]
    return remember(res, locale) { ShoppingWords(res) }
}

/** [ShoppingWords.row] in the screen's language. */
@Composable
fun rowText(row: ShoppingRow): String = shoppingWords().row(row)

/** [ShoppingWords.amount] in the screen's language. */
@Composable
fun amountText(amount: RowAmount): String? = shoppingWords().amount(amount)

/** [ShoppingWords.uses] in the screen's language. */
@Composable
fun usesText(row: ShoppingRow): String? = shoppingWords().uses(row)

private val GLUE = setOf("of", "de", "do", "da")

/** "lemon juice" bought as "lemon" is for its "juice"; "suco de limão" for its "suco". The whole name when nothing's left. */
internal fun useWord(forName: String, name: String): String {
    // Word by word, singular and without accents, so a row typed as "lemons" still takes "lemon" out of "lemon juice".
    fun word(w: String) = Aisles.key(IngredientNames.singular(w))
    val bought = name.split(' ').map(::word).toSet()
    val left = forName.split(' ').filter { word(it) !in bought }.dropWhile { it.lowercase() in GLUE }.dropLastWhile { it.lowercase() in GLUE }
    return left.joinToString(" ").ifBlank { forName }
}
