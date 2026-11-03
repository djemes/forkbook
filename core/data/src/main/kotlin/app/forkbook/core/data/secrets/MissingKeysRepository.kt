package app.forkbook.core.data.secrets

import app.forkbook.core.data.ai.AiRepository
import app.forkbook.core.data.settings.DevicePrefs
import app.forkbook.core.data.settings.KeyNotes
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.model.ProviderId
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** A key the app had but this phone doesn't (after Android restored the app onto it). */
data class MissingKey(
    /** [MissingKeysRepository.USDA], [MissingKeysRepository.YOUTUBE] or "ai:<profileId>". */
    val id: String,
    /** The AI service's name; null for a food-database key. */
    val profileName: String?,
) {
    val isAi: Boolean get() = profileName != null
}

/**
 * Forkcast's `MissingKeysRepository` (Phase 7.3): Android's own backup never carries keys (CLAUDE.md rule 6), so after it
 * restores Forkbook onto a phone the keys are gone while the settings and AI services came back. This lists what's
 * missing: AI services that are on, need a key and have none, and the food-database keys that had been saved.
 */
interface MissingKeysRepository {
    val missing: Flow<List<MissingKey>>

    /** "Not now": stops asking about these keys on this phone. */
    suspend fun dismiss(ids: Collection<String>)

    /** A food-database key was removed on purpose: it isn't missing. */
    suspend fun keyRemoved(name: SecretName)

    /** Notes each food-database key as it's saved, so a restored phone knows it had one. */
    fun start(scope: CoroutineScope)

    companion object {
        const val USDA = "usda"
        const val YOUTUBE = "youtube"
    }
}

@Singleton
class DefaultMissingKeysRepository @Inject constructor(
    private val ai: AiRepository,
    private val secrets: SecretStore,
    private val settings: SettingsRepository,
    private val device: DevicePrefs,
) : MissingKeysRepository {

    override val missing: Flow<List<MissingKey>> =
        combine(ai.profiles, secrets.present, settings.settings, device.state) { profiles, present, s, d ->
            // With AI help off, a missing AI key is no reason to speak up.
            val aiMissing = profiles.filter { s.ai.enabled }
                // OpenAI-compatible servers (one at home, say) can work without a key.
                .filter { it.profile.enabled && !it.hasKey && it.profile.provider != ProviderId.OPENAI_COMPAT }
                .map { MissingKey("ai:${it.profile.id}", it.profile.name) }
            val usda = MissingKey(MissingKeysRepository.USDA, null).takeIf { s.keyNotes.usdaKeySaved && SecretName.USDA_API_KEY !in present }
            val youtube = MissingKey(MissingKeysRepository.YOUTUBE, null).takeIf { s.keyNotes.youtubeKeySaved && SecretName.YOUTUBE_API_KEY !in present }
            (aiMissing + listOfNotNull(usda, youtube)).filter { it.id !in d.dismissedMissingKeys }
        }.onStart { secrets.refresh() }.distinctUntilChanged()

    override suspend fun dismiss(ids: Collection<String>) = device.update { it.copy(dismissedMissingKeys = it.dismissedMissingKeys + ids) }

    override suspend fun keyRemoved(name: SecretName) = note(name, saved = false)

    override fun start(scope: CoroutineScope) {
        scope.launch {
            secrets.refresh()
            secrets.present.collect { present ->
                val notes = settings.settings.first().keyNotes
                val dismissed = device.state.value.dismissedMissingKeys
                // Noted once; a key saved again also clears an old "Not now" for it.
                if (SecretName.USDA_API_KEY in present && (!notes.usdaKeySaved || MissingKeysRepository.USDA in dismissed)) {
                    note(SecretName.USDA_API_KEY, saved = true)
                }
                if (SecretName.YOUTUBE_API_KEY in present && (!notes.youtubeKeySaved || MissingKeysRepository.YOUTUBE in dismissed)) {
                    note(SecretName.YOUTUBE_API_KEY, saved = true)
                }
            }
        }
    }

    private suspend fun note(name: SecretName, saved: Boolean) {
        val id = when (name) {
            SecretName.USDA_API_KEY -> MissingKeysRepository.USDA
            SecretName.YOUTUBE_API_KEY -> MissingKeysRepository.YOUTUBE
            else -> return
        }
        // Saving a key again clears an old "Not now" for it (first, so the note never arrives before it).
        if (saved) device.update { it.copy(dismissedMissingKeys = it.dismissedMissingKeys - id) }
        settings.update { s ->
            val notes: KeyNotes = when (name) {
                SecretName.USDA_API_KEY -> s.keyNotes.copy(usdaKeySaved = saved)
                else -> s.keyNotes.copy(youtubeKeySaved = saved)
            }
            s.copy(keyNotes = notes)
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class MissingKeysModule {
    @Binds
    abstract fun missingKeys(impl: DefaultMissingKeysRepository): MissingKeysRepository
}
