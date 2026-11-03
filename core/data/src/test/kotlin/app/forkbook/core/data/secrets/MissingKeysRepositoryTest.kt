package app.forkbook.core.data.secrets

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.ai.AiTestKit
import app.forkbook.core.data.settings.DevicePrefs
import app.forkbook.core.data.settings.DeviceState
import app.forkbook.core.model.ProviderId
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/** After Android restores Forkbook onto a phone, the settings and AI services are back but the keys aren't. */
@RunWith(AndroidJUnit4::class)
class MissingKeysRepositoryTest {

    private val kit = AiTestKit()
    private val device = DevicePrefs(kit.context).also { d -> d.update { DeviceState() } }
    private val repo = DefaultMissingKeysRepository(kit.repo, kit.secrets, kit.settings, device)

    @After fun close() = kit.close()

    /** What Android's restore leaves: everything but the keys. */
    private suspend fun keysGone() = kit.secrets.replaceAll(emptyMap())

    @Test fun anAiServiceThatHadAKeyIsNamed() = runTest {
        kit.add("Gemini", key = "AIza-test-key")
        assertThat(repo.missing.first()).isEmpty()
        keysGone()
        assertThat(repo.missing.first().map { it.profileName }).containsExactly("Gemini")
    }

    @Test fun aServerAtHomeAndAiHelpOffAreNoReasonToAsk() = runTest {
        kit.add("Home", key = "", provider = ProviderId.OPENAI_COMPAT, model = "llama")
        assertThat(repo.missing.first()).isEmpty()
        kit.add("Gemini", key = "AIza-test-key")
        keysGone()
        kit.settings.update { it.copy(ai = it.ai.copy(enabled = false)) }
        assertThat(repo.missing.first()).isEmpty()
    }

    @Test fun foodDatabaseKeysAreNotedAsTheyreSavedAndNamedWhenGone() = runTest {
        repo.start(backgroundScope)
        kit.secrets.set(SecretName.USDA_API_KEY, "usda-test-key")
        kit.secrets.set(SecretName.YOUTUBE_API_KEY, "yt-test-key")
        kit.settings.settings.first { it.keyNotes.usdaKeySaved && it.keyNotes.youtubeKeySaved }
        assertThat(repo.missing.first()).isEmpty()
        keysGone()
        assertThat(repo.missing.first().map { it.id }).containsExactly(MissingKeysRepository.USDA, MissingKeysRepository.YOUTUBE)
        // Removed on purpose: not missing.
        repo.keyRemoved(SecretName.YOUTUBE_API_KEY)
        assertThat(repo.missing.first().map { it.id }).containsExactly(MissingKeysRepository.USDA)
    }

    @Test fun notNowStopsAskingUntilTheKeyIsSavedAgain() = runTest {
        repo.start(backgroundScope)
        kit.secrets.set(SecretName.USDA_API_KEY, "usda-test-key")
        kit.settings.settings.first { it.keyNotes.usdaKeySaved }
        keysGone()
        repo.dismiss(listOf(MissingKeysRepository.USDA))
        assertThat(repo.missing.first()).isEmpty()
        kit.secrets.set(SecretName.USDA_API_KEY, "usda-test-key")
        device.state.first { MissingKeysRepository.USDA !in it.dismissedMissingKeys }
        keysGone()
        assertThat(repo.missing.first().map { it.id }).containsExactly(MissingKeysRepository.USDA)
    }
}
