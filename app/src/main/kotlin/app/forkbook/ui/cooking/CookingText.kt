package app.forkbook.ui.cooking

import android.content.res.Resources
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import app.forkbook.R
import app.forkbook.core.domain.cooking.CookingLine
import app.forkbook.core.domain.cooking.StepPart
import app.forkbook.core.domain.units.DisplayAmount
import app.forkbook.core.domain.units.KitchenNumber
import app.forkbook.core.domain.units.TemperatureConverter
import app.forkbook.core.model.Dimension
import app.forkbook.core.model.MeasureUnit
import app.forkbook.ui.format.Formats
import app.forkbook.ui.format.countedAmount
import java.util.Locale

private fun number(n: KitchenNumber, locale: Locale): String = Formats.kitchen(n, locale)

/** [withUnit] in the screen's language. */
@Composable
internal fun withUnit(number: String, count: Double, unit: MeasureUnit?, unitWord: String?): String =
    withUnit(LocalResources.current, number, count, unit, unitWord)

/** A number and unit, "2 cups" or "250 g", in [res]'s language: for the screen and for files (the shopping list's export). Counted units keep the recipe's own word. */
internal fun withUnit(res: Resources, number: String, count: Double, unit: MeasureUnit?, unitWord: String?): String = when {
    unit == null -> number
    unit.dimension == Dimension.COUNT -> when {
        unitWord != null -> res.getString(R.string.cooking_amount_counted, number, unitWord)
        // A unit the line's parts gave that its words don't use (format 2): the app's own word for it.
        else -> countedAmount(unit)?.let { res.getQuantityString(it, Formats.pluralCount(count), number) } ?: number
    }
    else -> when (unit) {
        MeasureUnit.GRAM -> res.getString(R.string.amount_g, number)
        MeasureUnit.KILOGRAM -> res.getString(R.string.amount_kg, number)
        MeasureUnit.MILLIGRAM -> res.getString(R.string.amount_mg, number)
        MeasureUnit.OUNCE -> res.getString(R.string.amount_oz, number)
        MeasureUnit.POUND -> res.getString(R.string.amount_lb, number)
        MeasureUnit.MILLILITER -> res.getString(R.string.amount_ml, number)
        MeasureUnit.CENTILITER -> res.getString(R.string.amount_cl, number)
        MeasureUnit.DECILITER -> res.getString(R.string.amount_dl, number)
        MeasureUnit.LITER -> res.getString(R.string.amount_l, number)
        MeasureUnit.FLUID_OUNCE -> res.getString(R.string.amount_fl_oz, number)
        MeasureUnit.TEASPOON -> res.getQuantityString(R.plurals.amount_tsp, Formats.pluralCount(count), number)
        MeasureUnit.TABLESPOON -> res.getQuantityString(R.plurals.amount_tbsp, Formats.pluralCount(count), number)
        MeasureUnit.CUP -> res.getQuantityString(R.plurals.amount_cup, Formats.pluralCount(count), number)
        MeasureUnit.PINT -> res.getQuantityString(R.plurals.amount_pint, Formats.pluralCount(count), number)
        MeasureUnit.QUART -> res.getQuantityString(R.plurals.amount_quart, Formats.pluralCount(count), number)
        MeasureUnit.GALLON -> res.getQuantityString(R.plurals.amount_gallon, Formats.pluralCount(count), number)
        else -> number
    }
}

/** The amount in words, marked "≈" when it went through a density (CK-8). */
@Composable
private fun amountText(amount: DisplayAmount, unitWord: String?): String {
    val locale = LocalConfiguration.current.locales[0]
    val low = number(amount.number, locale)
    val range = amount.numberMax?.let { stringResource(R.string.cooking_amount_range, low, number(it, locale)) } ?: low
    val text = withUnit(range, amount.numberMax?.value ?: amount.number.value, amount.unit, unitWord)
    return if (amount.approximate) stringResource(R.string.cooking_amount_about, text) else text
}

/** The line's amount as it shows: scaled or converted, else as written. Null for a line with none. */
@Composable
fun lineAmountText(line: CookingLine): String? = line.amount?.let { amountText(it, line.unitWord) } ?: line.writtenAmount

/** A counted fraction's weight, "(≈ 75 g)", for after the line (CK-7). */
@Composable
fun lineWeightText(line: CookingLine): String? {
    val locale = LocalConfiguration.current.locales[0]
    return line.amount?.gramsHint?.let {
        stringResource(R.string.cooking_amount_weight, stringResource(R.string.amount_g, Formats.number(Math.round(it).toDouble(), locale)))
    }
}

/** The ingredient line in the cooking role: the amount in 600, and a counted fraction's weight at the end (CK-7, planning/DESIGN.md §3). */
@Composable
fun cookingLineText(line: CookingLine): AnnotatedString {
    val amount = lineAmountText(line)
    val weight = lineWeightText(line)
    return buildAnnotatedString {
        if (amount != null) {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(amount) }
            append(" ")
        }
        append(line.rest)
        if (weight != null) {
            append(" ")
            append(weight)
        }
    }
}

@Composable
private fun temperatureText(part: StepPart.Temperature): String {
    val value = Formats.number(part.value, LocalConfiguration.current.locales[0])
    return stringResource(if (part.scale == TemperatureConverter.Scale.CELSIUS) R.string.cooking_temperature_c else R.string.cooking_temperature_f, value)
}

/** A step's text with durations highlighted and tappable. The chips under the text are the larger targets. */
@Composable
fun stepText(parts: List<StepPart>, onDuration: (StepPart.Duration) -> Unit): AnnotatedString {
    val colors = MaterialTheme.colorScheme
    val temperatures = parts.filterIsInstance<StepPart.Temperature>().associateWith { temperatureText(it) }
    val styles = TextLinkStyles(SpanStyle(background = colors.primaryContainer, color = colors.onPrimaryContainer))
    return buildAnnotatedString {
        for (part in parts) {
            when (part) {
                is StepPart.Words -> append(part.text)
                is StepPart.Duration -> withLink(LinkAnnotation.Clickable(part.text, styles) { onDuration(part) }) { append(part.text) }
                is StepPart.Temperature -> append(temperatures.getValue(part))
            }
        }
    }
}
