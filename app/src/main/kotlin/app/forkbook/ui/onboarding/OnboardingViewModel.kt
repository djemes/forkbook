package app.forkbook.ui.onboarding

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.core.data.ai.AiRepository
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.model.EnergyUnit
import app.forkbook.core.model.UnitSystem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

/** First run after the agreement (FIRST-2). */
enum class OnboardingStep { WELCOME, UNITS, EXTRAS }

/** [aiReady]: an AI service is set up, so the extras' AI card says Ready, as Forkcast's does. */
data class OnboardingUiState(
    val step: OnboardingStep,
    val units: UnitSystem,
    val energy: EnergyUnit = EnergyUnit.KCAL,
    val aiReady: Boolean = false,
) {
    val stepIndex: Int get() = step.ordinal
    val stepCount: Int get() = OnboardingStep.entries.size
    val isLast: Boolean get() = stepIndex == stepCount - 1
}

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val savedState: SavedStateHandle,
    ai: AiRepository,
) : ViewModel() {

    private val step = savedState.getStateFlow(KEY_STEP, OnboardingStep.WELCOME)
    private val units = savedState.getStateFlow(KEY_UNITS, UnitSystem.forCountry(Locale.getDefault().country))

    private val energy = savedState.getStateFlow(KEY_ENERGY, EnergyUnit.KCAL)

    // The AI card is always there, so the extras step is shown on every Android version (before Phase 5.1 it was skipped below Android 13).
    // aiReady starts false, so the steps never wait for the database.
    private val aiReady = ai.profiles.map { list -> list.any { it.profile.enabled } }.onStart { emit(false) }

    val state: StateFlow<OnboardingUiState> = combine(step, units, energy, aiReady) { s, u, e, ready -> OnboardingUiState(s, u, e, ready) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, OnboardingUiState(step.value, units.value, energy.value))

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

    fun chooseEnergy(choice: EnergyUnit) {
        savedState[KEY_ENERGY] = choice
    }

    /** Saving the units is what marks first run as done. */
    fun finish() = viewModelScope.launch {
        settings.update { it.copy(units = units.value, energy = energy.value) }
        finishedChannel.send(Unit)
    }

    private companion object {
        const val KEY_STEP = "step"
        const val KEY_UNITS = "units"
        const val KEY_ENERGY = "energy"
    }
}
