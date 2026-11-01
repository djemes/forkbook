package app.forkbook.ui.onboarding

import android.os.Build
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.model.UnitSystem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

/** First run after the agreement (FIRST-2). */
enum class OnboardingStep { WELCOME, UNITS, EXTRAS }

/** [extras]: before Android 13 notifications need no permission, so the only card has nothing to offer. */
data class OnboardingUiState(val step: OnboardingStep, val units: UnitSystem, val extras: Boolean = true) {
    val stepIndex: Int get() = step.ordinal
    val stepCount: Int get() = if (extras) OnboardingStep.entries.size else OnboardingStep.entries.size - 1
    val isLast: Boolean get() = stepIndex == stepCount - 1
}

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val step = savedState.getStateFlow(KEY_STEP, OnboardingStep.WELCOME)
    private val units = savedState.getStateFlow(KEY_UNITS, UnitSystem.forCountry(Locale.getDefault().country))

    private val extras = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    val state: StateFlow<OnboardingUiState> = combine(step, units) { s, u -> OnboardingUiState(s, u, extras) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, OnboardingUiState(step.value, units.value, extras))

    private val finishedChannel = Channel<Unit>(Channel.CONFLATED)
    val finished = finishedChannel.receiveAsFlow()

    fun next() {
        savedState[KEY_STEP] = OnboardingStep.entries[step.value.ordinal + 1]
    }

    fun back() {
        savedState[KEY_STEP] = OnboardingStep.entries[step.value.ordinal - 1]
    }

    fun notificationsAsked() = viewModelScope.launch {
        settings.update { it.copy(notifications = it.notifications.copy(permissionAsked = true)) }
    }

    fun chooseUnits(choice: UnitSystem) {
        savedState[KEY_UNITS] = choice
    }

    /** Saving the units is what marks first run as done. */
    fun finish() = viewModelScope.launch {
        settings.update { it.copy(units = units.value) }
        finishedChannel.send(Unit)
    }

    private companion object {
        const val KEY_STEP = "step"
        const val KEY_UNITS = "units"
    }
}
