package app.forkbook.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/** WCAG AA contrast on the color tokens: 4.5:1 for text, 3:1 for graphics. */
class ContrastTest {

    private fun contrast(a: Color, b: Color): Double {
        val l1 = a.luminance().toDouble()
        val l2 = b.luminance().toDouble()
        return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
    }

    private fun check(name: String, fg: Color, bg: Color, min: Double) {
        val ratio = contrast(fg, bg)
        assertWithMessage("$name contrast %.2f < %.1f".format(ratio, min)).that(ratio).isAtLeast(min)
    }

    private fun textPairs(s: ColorScheme, brand: ForkbookColors) = listOf(
        Triple("ink on porcelain", s.onBackground, s.background),
        Triple("ink on surface", s.onSurface, s.surfaceContainerLow),
        Triple("muted on porcelain", s.onSurfaceVariant, s.background),
        Triple("muted on surface", s.onSurfaceVariant, s.surfaceContainerLow),
        Triple("onPrimary on tomato", s.onPrimary, s.primary),
        Triple("tomato text on porcelain", s.primary, s.background),
        Triple("tomato text on surface", s.primary, s.surfaceContainerLow),
        Triple("tomato text on container", s.primary, s.surfaceContainerHigh),
        Triple("onSecondary on pine", s.onSecondary, s.secondary),
        Triple("pine text on porcelain", s.secondary, s.background),
        Triple("pine text on surface", s.secondary, s.surfaceContainerLow),
        Triple("pineDeep text on container", brand.pineDeep, s.surfaceContainerHigh),
        Triple("onTertiary on plum", s.onTertiary, s.tertiary),
        Triple("plum text on surface", s.tertiary, s.surfaceContainerLow),
        Triple("plum text on porcelain", s.tertiary, s.background),
        Triple("error on surface", s.error, s.surfaceContainerLow),
        Triple("error on porcelain", s.error, s.background),
        Triple("onError on error", s.onError, s.error),
        Triple("onPrimaryContainer", s.onPrimaryContainer, s.primaryContainer),
        Triple("onSecondaryContainer", s.onSecondaryContainer, s.secondaryContainer),
        Triple("onTertiaryContainer", s.onTertiaryContainer, s.tertiaryContainer),
        Triple("onErrorContainer", s.onErrorContainer, s.errorContainer),
    )

    @Test fun lightTextMeetsAA() = textPairs(LightColorScheme, LightForkbookColors).forEach { (name, fg, bg) -> check(name, fg, bg, 4.5) }

    @Test fun darkTextMeetsAA() = textPairs(DarkColorScheme, DarkForkbookColors).forEach { (name, fg, bg) -> check(name, fg, bg, 4.5) }

    /** Nutrient bars and icons are graphics: 3:1 against the surface they sit on. */
    @Test fun graphicsMeetThreeToOne() {
        for (c in listOf(LightForkbookColors, DarkForkbookColors)) {
            for ((name, color) in listOf(
                "tomato" to c.tomato, "pine" to c.pine, "plum" to c.plum,
                "protein" to c.protein, "fat" to c.fat, "fiber" to c.fiber,
            )) {
                check("$name on surface", color, c.surface, 3.0)
            }
        }
    }

    /** A button and an error must not look alike: this is why Forkbook's error isn't Forkcast's red. */
    @Test fun errorIsNotPrimary() {
        for ((primary, error) in listOf(
            LightColorScheme.primary to LightColorScheme.error,
            DarkColorScheme.primary to DarkColorScheme.error,
        )) {
            val hueGap = kotlin.math.abs(hue(primary) - hue(error)).let { minOf(it, 360f - it) }
            assertThat(hueGap).isAtLeast(25f)
        }
    }

    private fun hue(c: Color): Float {
        val max = maxOf(c.red, c.green, c.blue)
        val delta = max - minOf(c.red, c.green, c.blue)
        val sector = when (max) {
            c.red -> (c.green - c.blue) / delta
            c.green -> (c.blue - c.red) / delta + 2
            else -> (c.red - c.green) / delta + 4
        }
        return (sector * 60 + 360) % 360
    }
}
