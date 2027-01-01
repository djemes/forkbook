package app.forkbook.ui.format

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.icu.util.ULocale
import app.forkbook.core.domain.units.KitchenNumber
import java.text.NumberFormat
import java.text.ParsePosition
import java.util.Locale
import kotlin.math.ceil

/** Locale-aware number and time formatting (CLAUDE.md rule 7). Never build these strings by hand. */
object Formats {

    /** "35 min", "1 hr, 15 min" in English; each language gets its own words and order. */
    fun duration(minutes: Int, locale: Locale): String {
        val hours = minutes / MINUTES_PER_HOUR
        val rest = minutes % MINUTES_PER_HOUR
        val parts = buildList {
            if (hours > 0) add(Measure(hours, MeasureUnit.HOUR))
            if (rest > 0 || hours == 0) add(Measure(rest, MeasureUnit.MINUTE))
        }
        return MeasureFormat.getInstance(ULocale.forLocale(locale), MeasureFormat.FormatWidth.SHORT).formatMeasures(*parts.toTypedArray())
    }

    /** A timer's length: "25 min", "1 hr, 30 min", "45 sec". */
    fun duration(ms: Long, locale: Locale): String {
        val seconds = ms / MS_PER_SECOND
        val parts = buildList {
            val hours = seconds / SECONDS_PER_HOUR
            val minutes = seconds % SECONDS_PER_HOUR / MINUTES_PER_HOUR
            val rest = seconds % MINUTES_PER_HOUR
            if (hours > 0) add(Measure(hours, MeasureUnit.HOUR))
            if (minutes > 0) add(Measure(minutes, MeasureUnit.MINUTE))
            if (rest > 0 || isEmpty()) add(Measure(rest, MeasureUnit.SECOND))
        }
        return MeasureFormat.getInstance(ULocale.forLocale(locale), MeasureFormat.FormatWidth.SHORT).formatMeasures(*parts.toTypedArray())
    }

    /** A countdown: "12:34", "1:05:00". Rounds up, so it reaches 0:00 as the timer ends, not a second before. */
    fun countdown(ms: Long, locale: Locale): String {
        val seconds = (ms + MS_PER_SECOND - 1) / MS_PER_SECOND
        val hours = seconds / SECONDS_PER_HOUR
        val minutes = seconds % SECONDS_PER_HOUR / MINUTES_PER_HOUR
        val rest = seconds % MINUTES_PER_HOUR
        return if (hours > 0) "%d:%02d:%02d".format(locale, hours, minutes, rest) else "%d:%02d".format(locale, minutes, rest)
    }

    private val VULGAR = mapOf(
        (1 to 2) to "½", (1 to 3) to "⅓", (2 to 3) to "⅔", (1 to 4) to "¼", (3 to 4) to "¾", (1 to 8) to "⅛", (3 to 8) to "⅜", (5 to 8) to "⅝", (7 to 8) to "⅞",
    )

    /** A kitchen number as a cook reads it: "1½", "¼", "250", "1,5". */
    fun kitchen(n: KitchenNumber, locale: Locale): String {
        val fraction = VULGAR[n.numerator to n.denominator]
        return when {
            !n.isFraction || fraction == null -> number(n.value, locale)
            n.whole == 0 -> fraction
            else -> number(n.whole.toDouble(), locale) + fraction
        }
    }

    /** Up to two decimals, the locale's separators: "2", "1.5", "1,5". */
    fun number(value: Double, locale: Locale): String =
        NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2 }.format(value)

    /** "35%", as the language writes it. */
    fun percent(fraction: Double, locale: Locale): String = NumberFormat.getPercentInstance(locale).format(fraction)

    /** [number] for a text field: no thousands separator, which [parseNumber] doesn't take ("2092", not "2,092"). */
    fun editable(value: Double, locale: Locale): String =
        NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2; isGroupingUsed = false }.format(value)

    /**
     * A number the user typed. The locale's own form first ("1,5" in pt-BR), then the plain dot form, which
     * phone keyboards often offer whatever the language. Null unless the whole text is a number.
     */
    fun parseNumber(text: String, locale: Locale): Double? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        for (format in listOf(NumberFormat.getNumberInstance(locale), NumberFormat.getNumberInstance(Locale.ROOT))) {
            format.isGroupingUsed = false
            val position = ParsePosition(0)
            val parsed = format.parse(trimmed, position)
            if (parsed != null && position.index == trimmed.length) return parsed.toDouble()
        }
        return null
    }

    /** Whole minutes the user typed, or null. */
    fun parseMinutes(text: String): Int? = text.trim().takeIf { it.isNotEmpty() }?.toIntOrNull()

    /**
     * Android plural resources take whole numbers. Fractional servings ("1.5 servings") round up, which picks
     * the plural form for the larger amount; the number itself is shown as written.
     */
    fun pluralCount(value: Double): Int = ceil(value).toInt()

    private const val MINUTES_PER_HOUR = 60
    private const val SECONDS_PER_HOUR = 3600
    private const val MS_PER_SECOND = 1000L
}
