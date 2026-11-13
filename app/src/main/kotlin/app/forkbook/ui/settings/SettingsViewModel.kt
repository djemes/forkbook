package app.forkbook.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.core.data.settings.AppSettings
import app.forkbook.core.data.settings.CookingSettings
import app.forkbook.core.data.settings.PantrySettings
import app.forkbook.core.data.settings.ImportSettings
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.data.settings.ThemeMode
import app.forkbook.core.model.EnergyUnit
import app.forkbook.core.model.UnitSystem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The simple settings screens: Appearance, Units, Cooking and Meal targets. */
@HiltViewModel
class SettingsViewModel @Inject constructor(private val repository: SettingsRepository) : ViewModel() {

    val settings: StateFlow<AppSettings?> = repository.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setTheme(theme: ThemeMode) = viewModelScope.launch {
        repository.update { it.copy(appearance = it.appearance.copy(theme = theme)) }
    }

    fun setDynamicColor(on: Boolean) = viewModelScope.launch {
        repository.update { it.copy(appearance = it.appearance.copy(dynamicColor = on)) }
    }

    fun setUnits(units: UnitSystem) = viewModelScope.launch {
        repository.update { it.copy(units = units) }
    }

    fun setEnergy(energy: EnergyUnit) = viewModelScope.launch {
        repository.update { it.copy(energy = energy) }
    }

    fun setCooking(change: (CookingSettings) -> CookingSettings) = viewModelScope.launch {
        repository.update { it.copy(cooking = change(it.cooking)) }
    }

    /** Settings › Cooking › Pantry staples (Phase 8.17). */
    fun setPantry(pantry: PantrySettings) = viewModelScope.launch { repository.update { it.copy(pantry = pantry) } }

    fun setImports(change: (ImportSettings) -> ImportSettings) = viewModelScope.launch {
        repository.update { it.copy(imports = change(it.imports)) }
    }

    /** [amount] in kcal, grams or minutes; null brings the default back (SET-5). */
    fun setMealTarget(word: TargetWord, amount: Double?) = viewModelScope.launch {
        repository.update { it.copy(mealTargets = word.set(it.mealTargets, amount)) }
    }
}
