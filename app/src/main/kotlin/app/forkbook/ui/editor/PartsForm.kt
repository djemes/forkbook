package app.forkbook.ui.editor

import app.forkbook.core.domain.ingredient.IngredientNames
import app.forkbook.core.domain.ingredient.IngredientSplitter
import app.forkbook.core.model.Aisle
import app.forkbook.core.model.BuyItem
import app.forkbook.core.model.IngredientParts
import app.forkbook.core.model.MeasureUnit
import app.forkbook.ui.format.Formats
import java.util.Locale

enum class PartsError { AMOUNT, AMOUNT_MAX, BUY_AMOUNT }

/**
 * An ingredient line's parts as the editor's Details show them (Phase 8.17b), as typed: numbers stay text until
 * [toParts], so a half-typed "1," is never lost. A number left as it was keeps every decimal of [initial].
 */
data class PartsForm(
    val amount: String = "",
    val amountMax: String = "",
    val unit: MeasureUnit? = null,
    val name: String = "",
    val preparation: String = "",
    val note: String = "",
    /** Comma-separated. */
    val alternatives: String = "",
    /** Null is Automatic: the rules', then the shopping list's memory. */
    val aisle: Aisle? = null,
    val optional: Boolean = false,
    val toTaste: Boolean = false,
    val buyName: String = "",
    val buyAmount: String = "",
    val buyUnit: MeasureUnit? = null,
    /** The amount to buy was worked out by the rules; typing one makes it the user's. */
    val buyEstimate: Boolean = false,
    val initial: IngredientParts = IngredientParts(),
    val locale: Locale = Locale.ROOT,
) {
    fun errors(): Set<PartsError> = buildSet {
        val low = number(amount, initial.quantity)
        if (amount.isNotBlank() && low == null) add(PartsError.AMOUNT)
        if (amountMax.isNotBlank()) {
            val high = number(amountMax, initial.quantityMax)
            if (high == null || (low != null && high <= low)) add(PartsError.AMOUNT_MAX)
        }
        if (buyAmount.isNotBlank() && number(buyAmount, initial.buy?.quantity) == null) add(PartsError.BUY_AMOUNT)
    }

    /**
     * The parts to save on [line]. A blank food name is the rules' reading of the line, so a line always has one;
     * numbers that aren't numbers count as none ([errors] says so first).
     */
    fun toParts(line: String): IngredientParts {
        val quantity = number(amount, initial.quantity)
        val buy = buyName.trim().takeIf { it.isNotEmpty() }?.let { buyName ->
            BuyItem(IngredientNames.canonical(buyName).ifBlank { buyName }, number(buyAmount, initial.buy?.quantity), buyUnit, estimate = buyEstimate)
        }
        return IngredientParts(
            quantity = quantity,
            quantityMax = number(amountMax, initial.quantityMax)?.takeIf { quantity != null && it > quantity },
            unit = unit,
            name = IngredientNames.canonical(name).ifBlank { IngredientSplitter.split(line).canonicalName.ifBlank { line.trim().lowercase() } },
            preparation = preparation.trim().ifEmpty { null },
            note = note.trim().ifEmpty { null },
            optional = optional,
            toTaste = toTaste,
            alternatives = alternatives.split(',').map { it.trim() }.filter { it.isNotEmpty() },
            aisle = aisle,
            buy = buy,
        )
    }

    /** What's typed, read in [locale] or as a kitchen amount ("1/2", "1½"); [was] when the text is what it showed. */
    private fun number(text: String, was: Double?): Double? = when {
        text.isBlank() -> null
        was != null && text == format(was, locale) -> was
        else -> (Formats.parseNumber(text, locale) ?: IngredientSplitter.amountOf(text))?.takeIf { it > 0 }
    }

    companion object {
        fun of(parts: IngredientParts, locale: Locale) = PartsForm(
            amount = parts.quantity?.let { format(it, locale) }.orEmpty(),
            amountMax = parts.quantityMax?.let { format(it, locale) }.orEmpty(),
            unit = parts.unit,
            name = parts.name.orEmpty(),
            preparation = parts.preparation.orEmpty(),
            note = parts.note.orEmpty(),
            alternatives = parts.alternatives.joinToString(", "),
            aisle = parts.aisle,
            optional = parts.optional,
            toTaste = parts.toTaste,
            buyName = parts.buy?.name.orEmpty(),
            buyAmount = parts.buy?.quantity?.let { format(it, locale) }.orEmpty(),
            buyUnit = parts.buy?.unit,
            buyEstimate = parts.buy?.estimate ?: false,
            initial = parts,
            locale = locale,
        )

        private fun format(value: Double, locale: Locale) = Formats.number(value, locale)
    }
}
