package app.forkbook.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Forkbook brand tokens. Tomato takes the place of Forkcast's pine (owner, 2026-10-31); pine stays
 * as the secondary color, the family link. Neutrals and macro colors are Forkcast's. Error is wine,
 * because Forkcast's red is too close to tomato to tell a button from an error.
 */
@Immutable
data class ForkbookColors(
    val tomato: Color,
    val tomatoDeep: Color,
    val pine: Color,
    val pineDeep: Color,
    val apricot: Color,
    val plum: Color,
    val ink: Color,
    val porcelain: Color,
    val surface: Color,
    val muted: Color,
    val error: Color,
    val protein: Color,
    val carbs: Color,
    val fat: Color,
    val fiber: Color,
    /**
     * The macro and apricot hues as text: the light-theme bar colors fall below 4.5:1 on the light
     * surfaces, so words and numbers use these darker shades (5:1 or more on porcelain, white and
     * the containers). Bars and dots keep the brighter hues.
     */
    val proteinText: Color,
    val carbsText: Color,
    val fatText: Color,
    val apricotText: Color,
    /** A neutral grey for anything that's a guess, so it doesn't compete with real numbers. */
    val forecast: Color,
)

val LightForkbookColors = ForkbookColors(
    tomato = Color(0xFFB93622),
    tomatoDeep = Color(0xFF8F2415),
    pine = Color(0xFF0F7B5F),
    pineDeep = Color(0xFF0A5A46),
    apricot = Color(0xFFF08A3E),
    plum = Color(0xFF8C4A8E),
    ink = Color(0xFF14201B),
    porcelain = Color(0xFFF3F6F4),
    surface = Color(0xFFFFFFFF),
    muted = Color(0xFF5E6B65),
    error = Color(0xFF9B1B4B),
    protein = Color(0xFF4C6FFF),
    carbs = Color(0xFFD99A1E),
    fat = Color(0xFFD45D79),
    fiber = Color(0xFF3E9B62),
    proteinText = Color(0xFF3B57D9),
    carbsText = Color(0xFF8A5A00),
    fatText = Color(0xFFA8324F),
    apricotText = Color(0xFFA3500F),
    forecast = Color(0xFFAEB2B0),
)

val DarkForkbookColors = ForkbookColors(
    tomato = Color(0xFFFF8A73),
    tomatoDeep = Color(0xFFE85D45),
    pine = Color(0xFF5FCFA9),
    pineDeep = Color(0xFF3FAF8A),
    apricot = Color(0xFFFFB27A),
    plum = Color(0xFFD69AD8),
    ink = Color(0xFFE6EEEA),
    porcelain = Color(0xFF0E1512),
    surface = Color(0xFF16201C),
    muted = Color(0xFF9AA8A1),
    error = Color(0xFFFFB0CC),
    protein = Color(0xFF9DB0FF),
    carbs = Color(0xFFF2C46B),
    fat = Color(0xFFF29AAE),
    fiber = Color(0xFF86D3A3),
    // The dark-theme hues already read at 7:1 or more on the dark surfaces.
    proteinText = Color(0xFF9DB0FF),
    carbsText = Color(0xFFF2C46B),
    fatText = Color(0xFFF29AAE),
    apricotText = Color(0xFFFFB27A),
    forecast = Color(0xFF636866),
)

val LocalForkbookColors = staticCompositionLocalOf { LightForkbookColors }

// App background is porcelain; sheets and groups use the white/dark "surface" token,
// which maps to surfaceContainerLow (the M3 bottom-sheet default) and surfaceContainerLowest.
// secondaryContainer is the navigation indicator, so it's tomato-tinted, not green.
internal val LightColorScheme: ColorScheme = lightColorScheme(
    primary = LightForkbookColors.tomato,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDAD3),
    onPrimaryContainer = Color(0xFF3B0A02),
    inversePrimary = DarkForkbookColors.tomato,
    secondary = LightForkbookColors.pine,
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFE4DE),
    onSecondaryContainer = Color(0xFF3B0A02),
    tertiary = LightForkbookColors.plum,
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFCD7FC),
    onTertiaryContainer = Color(0xFF360E39),
    error = LightForkbookColors.error,
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFD9E2),
    onErrorContainer = Color(0xFF3E0021),
    background = LightForkbookColors.porcelain,
    onBackground = LightForkbookColors.ink,
    surface = LightForkbookColors.porcelain,
    onSurface = LightForkbookColors.ink,
    surfaceVariant = Color(0xFFDDE5E0),
    onSurfaceVariant = LightForkbookColors.muted,
    surfaceTint = LightForkbookColors.tomato,
    inverseSurface = Color(0xFF29332E),
    inverseOnSurface = Color(0xFFECF2EE),
    outline = Color(0xFF75827C),
    outlineVariant = Color(0xFFC9D3CE),
    scrim = Color(0xFF000000),
    surfaceBright = LightForkbookColors.porcelain,
    surfaceDim = Color(0xFFD6DDD9),
    surfaceContainerLowest = LightForkbookColors.surface,
    surfaceContainerLow = LightForkbookColors.surface,
    surfaceContainer = Color(0xFFEBF0ED),
    surfaceContainerHigh = Color(0xFFE5EBE8),
    surfaceContainerHighest = Color(0xFFDFE6E2),
)

internal val DarkColorScheme: ColorScheme = darkColorScheme(
    primary = DarkForkbookColors.tomato,
    onPrimary = Color(0xFF4A0F05),
    primaryContainer = Color(0xFF7A2212),
    onPrimaryContainer = Color(0xFFFFDAD3),
    inversePrimary = LightForkbookColors.tomato,
    secondary = DarkForkbookColors.pine,
    onSecondary = Color(0xFF003828),
    secondaryContainer = Color(0xFF5A2A20),
    onSecondaryContainer = Color(0xFFFFDAD3),
    tertiary = DarkForkbookColors.plum,
    onTertiary = Color(0xFF4C1C50),
    tertiaryContainer = Color(0xFF67366A),
    onTertiaryContainer = Color(0xFFFCD7FC),
    error = DarkForkbookColors.error,
    onError = Color(0xFF5F1131),
    errorContainer = Color(0xFF7D1240),
    onErrorContainer = Color(0xFFFFD9E2),
    background = DarkForkbookColors.porcelain,
    onBackground = DarkForkbookColors.ink,
    surface = DarkForkbookColors.porcelain,
    onSurface = DarkForkbookColors.ink,
    surfaceVariant = Color(0xFF3A4741),
    onSurfaceVariant = DarkForkbookColors.muted,
    surfaceTint = DarkForkbookColors.tomato,
    inverseSurface = DarkForkbookColors.ink,
    inverseOnSurface = Color(0xFF29332E),
    outline = Color(0xFF7D8A84),
    outlineVariant = Color(0xFF3A4741),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF333D38),
    surfaceDim = DarkForkbookColors.porcelain,
    surfaceContainerLowest = Color(0xFF09100D),
    surfaceContainerLow = DarkForkbookColors.surface,
    surfaceContainer = Color(0xFF1A2420),
    surfaceContainerHigh = Color(0xFF242E2A),
    surfaceContainerHighest = Color(0xFF2F3934),
)
