package app.forkbook.ui.format

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.icu.util.ULocale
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

    /** Up to two decimals, the locale's separators: "2", "1.5", "1,5". */
    fun number(value: Double, locale: Locale): String =
        NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2 }.format(value)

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
}
