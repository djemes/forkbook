package app.forkbook.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.core.data.secrets.MissingKeysRepository
import app.forkbook.core.data.secrets.SecretName
import app.forkbook.core.data.secrets.SecretStore
import app.forkbook.core.data.settings.FoodDatabaseSettings
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.network.FoodApiError
import app.forkbook.core.network.UsdaClient
import app.forkbook.ui.common.SecretText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Where the USDA key check stands: Forkcast's pattern. */
sealed interface UsdaKeyCheck {
    data object Checking : UsdaKeyCheck

    /** Saved: after a passing check when [checked], otherwise through "Save anyway". */
    data class Saved(val checked: Boolean) : UsdaKeyCheck

    /** The check failed; [canSaveAnyway] unless USDA refused the key itself. */
    data class Failed(val error: FoodApiError) : UsdaKeyCheck {
        val canSaveAnyway: Boolean get() = error !is FoodApiError.InvalidKey
    }
}

data class FoodDatabasesUiState(
    val settings: FoodDatabaseSettings = FoodDatabaseSettings(),
    /** The saved keys, for the masked fields. They stay encrypted at rest and never print themselves. */
    val usdaKey: SecretText? = null,
    val youtubeKey: SecretText? = null,
    val check: UsdaKeyCheck? = null,
)

/** Settings › Food databases (SET-4). */
@HiltViewModel
class FoodDatabasesViewModel @Inject constructor(
    private val repository: SettingsRepository,
    private val secrets: SecretStore,
    private val usda: UsdaClient,
    private val missingKeys: MissingKeysRepository,
) : ViewModel() {

    private val check = MutableStateFlow<UsdaKeyCheck?>(null)

    /** The key being checked, kept only in memory for "Save anyway". */
    private var pending: String? = null

    private val keys = secrets.present.map { present ->
        saved(SecretName.USDA_API_KEY, present) to saved(SecretName.YOUTUBE_API_KEY, present)
    }

    val state: StateFlow<FoodDatabasesUiState> = combine(repository.settings, keys, check) { settings, (usdaKey, youtubeKey), keyCheck ->
        FoodDatabasesUiState(settings.foodDatabases, usdaKey, youtubeKey, keyCheck)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), FoodDatabasesUiState())

    private suspend fun saved(name: SecretName, present: Set<SecretName>): SecretText? =
        if (name in present) secrets.get(name)?.let(::SecretText) else null

    fun setUsdaOnline(on: Boolean) = viewModelScope.launch {
        repository.update { it.copy(foodDatabases = it.foodDatabases.copy(usdaOnline = on)) }
    }

    fun setOpenFoodFacts(on: Boolean) = viewModelScope.launch {
        repository.update { it.copy(foodDatabases = it.foodDatabases.copy(openFoodFacts = on)) }
    }

    /** Checks the key with FoodData Central first, then saves it. A busy server still means the key works. */
    fun saveUsdaKey(raw: String) = viewModelScope.launch {
        val key = raw.trim()
        if (key.isEmpty()) return@launch
        pending = key
        check.value = UsdaKeyCheck.Checking
        try {
            usda.testKey(key)
            save(key, checked = true)
        } catch (ignored: FoodApiError.RateLimited) {
            save(key, checked = true)
        } catch (e: FoodApiError) {
            check.value = UsdaKeyCheck.Failed(e)
        }
    }

    fun saveAnyway() = viewModelScope.launch { pending?.let { save(it, checked = false) } }

    fun dismissCheck() {
        pending = null
        check.value = null
    }

    private suspend fun save(key: String, checked: Boolean) {
        secrets.set(SecretName.USDA_API_KEY, key)
        pending = null
        check.value = UsdaKeyCheck.Saved(checked)
    }

    fun removeUsdaKey() = viewModelScope.launch {
        secrets.set(SecretName.USDA_API_KEY, null)
        missingKeys.keyRemoved(SecretName.USDA_API_KEY)
        check.value = null
    }

    /** A null or blank [key] removes it. Nothing here can check a YouTube key. */
    fun setYoutubeKey(key: String?) = viewModelScope.launch {
        secrets.set(SecretName.YOUTUBE_API_KEY, key)
        if (key.isNullOrBlank()) missingKeys.keyRemoved(SecretName.YOUTUBE_API_KEY)
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
