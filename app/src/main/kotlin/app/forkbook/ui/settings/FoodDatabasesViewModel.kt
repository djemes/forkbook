package app.forkbook.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.core.data.secrets.SecretName
import app.forkbook.core.data.secrets.SecretStore
import app.forkbook.core.data.settings.FoodDatabaseSettings
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.network.FoodApiError
import app.forkbook.core.network.UsdaClient
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class KeyTest { NONE, TESTING, OK, REJECTED, FAILED }

data class FoodDatabasesUiState(
    val settings: FoodDatabaseSettings = FoodDatabaseSettings(),
    /** The last characters of a saved key, to recognize it by. Null when there's none. The key itself never reaches the UI. */
    val usdaKeyEnding: String? = null,
    val youtubeKeyEnding: String? = null,
    val usdaTest: KeyTest = KeyTest.NONE,
)

/** Settings › Food databases (SET-4). Keys go straight to [SecretStore]; nothing here keeps one. */
@HiltViewModel
class FoodDatabasesViewModel @Inject constructor(
    private val repository: SettingsRepository,
    private val secrets: SecretStore,
    private val usda: UsdaClient,
) : ViewModel() {

    private val test = MutableStateFlow(KeyTest.NONE)

    private val endings = secrets.present.map { present ->
        ending(SecretName.USDA_API_KEY, present) to ending(SecretName.YOUTUBE_API_KEY, present)
    }

    val state: StateFlow<FoodDatabasesUiState> = combine(repository.settings, endings, test) { settings, (usdaKey, youtubeKey), keyTest ->
        FoodDatabasesUiState(settings.foodDatabases, usdaKey, youtubeKey, keyTest)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), FoodDatabasesUiState())

    private suspend fun ending(name: SecretName, present: Set<SecretName>): String? =
        if (name in present) secrets.get(name)?.takeLast(ENDING_LENGTH) else null

    fun setUsdaOnline(on: Boolean) = viewModelScope.launch {
        repository.update { it.copy(foodDatabases = it.foodDatabases.copy(usdaOnline = on)) }
    }

    fun setOpenFoodFacts(on: Boolean) = viewModelScope.launch {
        repository.update { it.copy(foodDatabases = it.foodDatabases.copy(openFoodFacts = on)) }
    }

    /** A null or blank [key] removes it. */
    fun setUsdaKey(key: String?) = viewModelScope.launch {
        test.value = KeyTest.NONE
        secrets.set(SecretName.USDA_API_KEY, key)
    }

    fun setYoutubeKey(key: String?) = viewModelScope.launch { secrets.set(SecretName.YOUTUBE_API_KEY, key) }

    /** Asks FoodData Central about the saved key, only when the user taps Test. */
    fun testUsdaKey() = viewModelScope.launch {
        val key = secrets.get(SecretName.USDA_API_KEY) ?: return@launch
        test.value = KeyTest.TESTING
        test.value = try {
            usda.testKey(key)
            KeyTest.OK
        } catch (ignored: FoodApiError.InvalidKey) {
            KeyTest.REJECTED
        } catch (ignored: FoodApiError) {
            KeyTest.FAILED
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        const val ENDING_LENGTH = 4
    }
}
