package app.forkbook.ui.onboarding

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

/** First run after the agreement (FIRST-2). The Extras step joins in Phase 3, with its first card. */
enum class OnboardingStep { WELCOME, UNITS }

data class OnboardingUiState(val step: OnboardingStep, val units: UnitSystem) {
    val stepIndex: Int get() = step.ordinal
    val stepCount: Int get() = OnboardingStep.entries.size
}

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val step = savedState.getStateFlow(KEY_STEP, OnboardingStep.WELCOME)
    private val units = savedState.getStateFlow(KEY_UNITS, UnitSystem.forCountry(Locale.getDefault().country))

    val state: StateFlow<OnboardingUiState> = combine(step, units, ::OnboardingUiState)
        .stateIn(viewModelScope, SharingStarted.Eagerly, OnboardingUiState(step.value, units.value))

    private val finishedChannel = Channel<Unit>(Channel.CONFLATED)
    val finished = finishedChannel.receiveAsFlow()

    fun next() {
        savedState[KEY_STEP] = OnboardingStep.UNITS
    }

    fun back() {
        savedState[KEY_STEP] = OnboardingStep.WELCOME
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
