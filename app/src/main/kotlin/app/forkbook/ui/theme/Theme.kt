package app.forkbook.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalContext

@Composable
fun ForkbookTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    useWallpaperColors: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        useWallpaperColors && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }
    val brand = if (darkTheme) DarkForkbookColors else LightForkbookColors

    CompositionLocalProvider(LocalForkbookColors provides brand) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = ForkbookTypography,
            content = content,
        )
    }
}

/** Brand tokens that Material roles don't cover (apricot, plum, nutrient colors). */
object ForkbookTheme {
    val colors: ForkbookColors
        @Composable @ReadOnlyComposable
        get() = LocalForkbookColors.current
}
