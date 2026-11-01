package app.forkbook

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.core.data.notify.OpenExtra
import app.forkbook.core.data.settings.ThemeMode
import app.forkbook.navigation.ForkbookNavHost
import app.forkbook.ui.common.ProvideLinkOpener
import app.forkbook.ui.legal.Agreement
import app.forkbook.ui.legal.AgreementScreen
import app.forkbook.ui.nutrition.LocalEnergyUnit
import app.forkbook.ui.theme.ForkbookTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    /** Where a notification asks to go, until the nav host has gone there. */
    private val openRequest = MutableStateFlow<String?>(null)

    // The app's own language on Android 10–12 (AppLanguage).
    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(AppLanguage.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        splash.setKeepOnScreenCondition { viewModel.start.value == null }
        enableEdgeToEdge()
        if (savedInstanceState == null) openRequest.value = intent?.getStringExtra(OpenExtra.NAME)
        setContent {
            val start by viewModel.start.collectAsStateWithLifecycle()
            val current = start ?: return@setContent
            val appearance = current.settings.appearance
            val dark = when (appearance.theme) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            // Status and navigation bar icons follow the app's theme, not just the system's.
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                )
                onDispose {}
            }

            ForkbookTheme(darkTheme = dark, useWallpaperColors = appearance.dynamicColor) {
                CompositionLocalProvider(LocalEnergyUnit provides current.settings.energy) {
                ProvideLinkOpener(dark) {
                    // The terms come before anything else, first run included (FIRST-1).
                    if (current.needsAgreement) {
                        AgreementScreen(
                            whatChanged = current.acceptedVersion?.let { Agreement.changes[Agreement.VERSION] },
                            onAccept = viewModel::acceptAgreement,
                            onDecline = ::finishAndRemoveTask,
                        )
                    } else {
                        // Decided once per launch, so finishing first run doesn't rebuild the graph mid-transition.
                        val needsOnboarding = remember { current.needsOnboarding }
                        val open by openRequest.collectAsStateWithLifecycle()
                        ForkbookNavHost(
                            startWithOnboarding = needsOnboarding,
                            openRequest = open,
                            onOpenHandled = { openRequest.value = null },
                        )
                    }
                }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.onForeground()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openRequest.value = intent.getStringExtra(OpenExtra.NAME)
    }
}
