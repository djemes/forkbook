package app.forkbook

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.core.data.imports.ImportRepository
import app.forkbook.core.data.settings.AppSettings
import app.forkbook.core.data.settings.ConsentRepository
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.data.timer.TimerEngine
import app.forkbook.ui.legal.Agreement
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * [needsAgreement]: the terms come before anything else (FIRST-1); [acceptedVersion] is the older version
 * accepted on this phone, if any, for the "What changed" note.
 */
data class AppStartState(
    val settings: AppSettings,
    val needsOnboarding: Boolean,
    val needsAgreement: Boolean = false,
    val acceptedVersion: Int? = null,
)

@HiltViewModel
class MainViewModel @Inject constructor(
    settingsRepository: SettingsRepository,
    private val consent: ConsentRepository,
    private val timers: TimerEngine,
    private val imports: ImportRepository,
) : ViewModel() {

    /** Null until settings are read; the splash screen stays up until then, so the app never flashes the wrong theme. */
    val start: StateFlow<AppStartState?> =
        combine(settingsRepository.settings, consent.agreement) { settings, agreement ->
            AppStartState(
                settings,
                needsOnboarding = settings.units == null,
                needsAgreement = Agreement.needsAcceptance(agreement?.version),
                acceptedVersion = agreement?.version,
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * Whenever the app comes to the front (Forkcast's `MainActivity.onStart`): a force stop leaves timers with no alarm
     * behind them, and a retry Doze held back runs now that the app is open.
     */
    fun onForeground() = viewModelScope.launch {
        timers.recover(restarted = false)
        imports.recover()
    }

    fun acceptAgreement() = consent.acceptAgreement(Agreement.VERSION, BuildConfig.VERSION_NAME)
}
