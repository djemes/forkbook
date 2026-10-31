package app.forkbook.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.core.data.settings.AppSettings
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.data.settings.ThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(private val repository: SettingsRepository) : ViewModel() {

    /** Null until the settings file has been read, so the app can keep the splash screen up. */
    val settings: StateFlow<AppSettings?> = repository.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setTheme(theme: ThemeMode) = viewModelScope.launch {
        repository.update { it.copy(appearance = it.appearance.copy(theme = theme)) }
    }

    fun setDynamicColor(on: Boolean) = viewModelScope.launch {
        repository.update { it.copy(appearance = it.appearance.copy(dynamicColor = on)) }
    }
}
