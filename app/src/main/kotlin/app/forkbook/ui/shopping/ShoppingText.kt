package app.forkbook.ui.shopping

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import app.forkbook.R
import app.forkbook.core.domain.cooking.CookingLines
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

/** "Garlic · 15 cloves (about 2 heads)", or the name alone when nothing says how much. */
@Composable
fun rowText(row: ShoppingRow): String {
    val locale = LocalConfiguration.current.locales[0]
    val amount = amountText(row.amount) ?: return rowName(row, locale)
    return stringResource(R.string.shopping_row, rowName(row, locale), amount)
}

/** The total: pieces side by side ("12 cloves + 1 tbsp"), with what's needed and how it's bought. Null when empty. */
@Composable
fun amountText(amount: RowAmount): String? {
    if (amount.pieces.isEmpty()) return null
    var text = pieceText(amount.pieces.first())
    amount.pieces.drop(1).forEach { text = stringResource(R.string.shopping_amount_plus, text, pieceText(it)) }
    return amount.hint?.let { stringResource(R.string.shopping_with_hint, text, pieceText(it)) } ?: text
}

@Composable
private fun pieceText(piece: AmountPiece): String {
    val locale = LocalConfiguration.current.locales[0]
    val low = Formats.kitchen(piece.number, locale)
    val number = piece.numberMax?.let { stringResource(R.string.cooking_amount_range, low, Formats.kitchen(it, locale)) } ?: low
    val withUnit = withUnit(number, (piece.numberMax ?: piece.number).value, piece.unit, null)
    return piece.need?.let { stringResource(R.string.shopping_you_need, withUnit, Formats.kitchen(it, locale)) } ?: withUnit
}

/** "for juice and zest": what a row is bought for, when that isn't itself. Null when it's bought as itself. */
@Composable
fun usesText(row: ShoppingRow): String? {
    val words = row.uses.map { useWord(it, row.name) }.distinct()
    if (words.isEmpty()) return null
    var list = words.last()
    if (words.size > 1) {
        list = stringResource(R.string.shopping_two, words[words.size - 2], list)
        words.dropLast(2).reversed().forEach { list = stringResource(R.string.shopping_list_item, it, list) }
    }
    return stringResource(R.string.shopping_for, list)
}

private val GLUE = setOf("of", "de", "do", "da")

/** "lemon juice" bought as "lemon" is for its "juice"; "suco de limão" for its "suco". The whole name when nothing's left. */
internal fun useWord(forName: String, name: String): String {
    val bought = name.lowercase().split(' ').toSet()
    val left = forName.split(' ').filter { it.lowercase() !in bought }.dropWhile { it.lowercase() in GLUE }.dropLastWhile { it.lowercase() in GLUE }
    return left.joinToString(" ").ifBlank { forName }
}
