package app.forkbook.core.domain.cooking

import app.forkbook.core.domain.timer.TimerParser
import app.forkbook.core.domain.timer.TimerSpan
import app.forkbook.core.domain.units.TemperatureConverter
import app.forkbook.core.model.UnitSystem

/** A piece of step text as cooking mode shows it. */
sealed interface StepPart {
    data class Words(val text: String) : StepPart

    /** A duration, shown in the recipe's words, that starts a timer (CK-4). */
    data class Duration(val text: String, val span: TimerSpan) : StepPart

    /** A temperature converted for the chosen units (CK-8). The app formats [value]. */
    data class Temperature(val value: Double, val scale: TemperatureConverter.Scale) : StepPart
}

/** Splits step text for display. Stored text is never converted (CLAUDE.md rule 13). */
object StepParts {

    private sealed interface Found {
        val range: IntRange
    }

    private data class FoundDuration(val span: TimerSpan) : Found {
        override val range get() = span.range
    }

    private data class FoundTemperature(override val range: IntRange, val value: Double, val scale: TemperatureConverter.Scale) : Found

    fun split(text: String, system: UnitSystem): List<StepPart> {
        val found = (TimerParser.find(text).map(::FoundDuration) + temperatures(text, system)).sortedBy { it.range.first }
        val parts = mutableListOf<StepPart>()
        var at = 0
        for (item in found) {
            if (item.range.first < at) continue
            if (item.range.first > at) parts += StepPart.Words(text.substring(at, item.range.first))
            parts += when (item) {
                is FoundDuration -> StepPart.Duration(text.substring(item.range), item.span)
                is FoundTemperature -> StepPart.Temperature(item.value, item.scale)
            }
            at = item.range.last + 1
        }
        if (at < text.length) parts += StepPart.Words(text.substring(at))
        return parts
    }

    /** The timers a step mentions, in order. */
    fun durations(text: String): List<StepPart.Duration> = TimerParser.find(text).map { StepPart.Duration(text.substring(it.range), it) }

    private fun temperatures(text: String, system: UnitSystem): List<FoundTemperature> {
        val target = when (system) {
            UnitSystem.AS_WRITTEN -> return emptyList()
            UnitSystem.METRIC -> TemperatureConverter.Scale.CELSIUS
            UnitSystem.US -> TemperatureConverter.Scale.FAHRENHEIT
        }
        return TemperatureConverter.find(text).mapNotNull { span ->
            TemperatureConverter.convert(span, target)?.let { FoundTemperature(span.range, it, target) }
        }
    }
}
