package app.forkbook

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.core.data.settings.ThemeMode
import app.forkbook.navigation.ForkbookApp
import app.forkbook.ui.settings.SettingsViewModel
import app.forkbook.ui.theme.ForkbookTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val settingsViewModel: SettingsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        // The splash stays until the settings are read, so the app never flashes the wrong theme.
        installSplashScreen().setKeepOnScreenCondition { settingsViewModel.settings.value == null }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by settingsViewModel.settings.collectAsStateWithLifecycle()
            val appearance = settings?.appearance
            val dark = when (appearance?.theme) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                else -> isSystemInDarkTheme()
            }
            ForkbookTheme(darkTheme = dark, useWallpaperColors = appearance?.dynamicColor == true) {
                ForkbookApp(versionName = BuildConfig.VERSION_NAME)
            }
        }
    }
}
