package app.forkbook.core.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.secrets.SecretStore
import app.forkbook.core.model.AiRecipient
import app.forkbook.core.model.ProviderId
import app.forkbook.core.network.ai.AiChain
import app.forkbook.core.network.ai.AiError
import app.forkbook.core.network.ai.AiProviderFactory
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/** Settings › AI services' list, ported from Forkcast's AiRepositoryTest. */
@RunWith(AndroidJUnit4::class)
class AiRepositoryTest {

    private val kit = AiTestKit()
    private val repo = kit.repo

    @After fun tearDown() = kit.close()

    private suspend fun order() = repo.profilesNow().sortedBy { it.order }.map { it.name to it.order }

    /** CLAUDE.md rule 4: nothing goes to a service before the user allows it, or after taking it back. */
    @Test fun noRequestWithoutPermission() = runTest {
        val gemini = AiRecipient.of(ProviderId.GEMINI, null)
        kit.consent.revokeAi(gemini)
        val id = kit.add("A", "AQ.key-a")
        val profile = repo.profile(id)!!

        assertThat(repo.test(id).exceptionOrNull()).isInstanceOf(AiError.NoConsent::class.java)
        assertThat(repo.testKey(ProviderId.GEMINI, profile.model, "AQ.key").exceptionOrNull()).isInstanceOf(AiError.NoConsent::class.java)
        assertThat(repo.listModels(ProviderId.GEMINI, null, id, null).exceptionOrNull()).isInstanceOf(AiError.NoConsent::class.java)
        assertThat(repo.providerFor(profile).testConnection().exceptionOrNull()).isInstanceOf(AiError.NoConsent::class.java)
        assertThat(kit.sent).isEmpty()

        kit.consent.allowAi(gemini)
        repo.test(id)
        assertThat(kit.sent).hasSize(1)

        kit.consent.revokeAi(gemini)
        repo.listModels(ProviderId.GEMINI, null, id, null)
        assertThat(kit.sent).hasSize(1)
    }

    /** An OpenAI-compatible server is its own recipient: allowing OpenRouter doesn't allow another host. */
    @Test fun permissionIsPerServer() = runTest {
        kit.consent.allowAi(AiRecipient.of(ProviderId.OPENAI_COMPAT, "https://openrouter.ai/api"))
        assertThat(repo.listModels(ProviderId.OPENAI_COMPAT, "https://example.org/v1", null, "k").exceptionOrNull()).isInstanceOf(AiError.NoConsent::class.java)
        assertThat(kit.sent).isEmpty()
        repo.listModels(ProviderId.OPENAI_COMPAT, "https://openrouter.ai/api", null, "k")
        assertThat(kit.sent.map { it.first }).containsExactly("openrouter.ai")
    }

    @Test fun savedKeysShowAfterRestart() = runTest {
        val id = kit.add("A", "AQ.key-a")
        val restarted = SecretStore(kit.secretsFile, { XorForTest }, Dispatchers.Unconfined)
        val providers = AiProviderFactory(io.ktor.client.HttpClient(), kit.defaults) { restarted.aiKey(it) }
        val repo2 = AiRepository(kit.db.aiDao(), restarted, providers, kit.defaults, kit.settings, { kit.now }, kit.consent)
        assertThat(repo2.profiles.first().single { it.profile.id == id }.hasKey).isTrue()
    }

    @Test fun deleteMovesTheRestUpAndUndoRestoresPlaceAndKey() = runTest {
        val a = kit.add("A", "AQ.key-a")
        val b = kit.add("B", "AIza-key-b")
        kit.add("C", "AQ.key-c")

        val deleted = repo.deleteProfile(b)!!
        assertThat(order()).containsExactly("A" to 0, "C" to 1).inOrder()
        assertThat(kit.secrets.aiKey(b)).isNull()
        assertThat(AiChain.usable(repo.profilesNow(), Instant.ofEpochMilli(kit.now)).map { it.name }).containsExactly("A", "C").inOrder()
        // The Undo token never prints the key.
        assertThat(deleted.toString()).doesNotContain("AIza-key-b")

        repo.restoreProfile(deleted)
        assertThat(order()).containsExactly("A" to 0, "B" to 1, "C" to 2).inOrder()
        assertThat(repo.savedKey(b)).isEqualTo("AIza-key-b")

        repo.deleteProfile(a)
        assertThat(order().first()).isEqualTo("B" to 0)
    }

    @Test fun deletingTwiceIsHarmless() = runTest {
        val a = kit.add("A", "k1")
        assertThat(repo.deleteProfile(a)).isNotNull()
        assertThat(repo.deleteProfile(a)).isNull()
        assertThat(repo.deleteProfile("missing")).isNull()
    }

    /** Flash-Lite is set up first, so the backup offered on its key is Flash, second in the order. */
    @Test fun backupModelIsFlashOnTheSameKeySecondInOrder() = runTest {
        val lite = kit.add("Gemini 3.5 Flash-Lite", "AQ.free-key")
        kit.add("Claude", "sk-ant-x", ProviderId.CLAUDE, "claude-haiku-5-5")
        val offer = repo.backupOffer()!!
        assertThat(offer.model).isEqualTo("gemini-3.8-flash")
        assertThat(offer.fromProfileId).isEqualTo(lite)

        val id = repo.addBackupModel()!!
        assertThat(repo.savedKey(id)).isEqualTo("AQ.free-key")
        assertThat(order().map { it.first }).containsExactly("Gemini 3.5 Flash-Lite", "Gemini 3.8 Flash", "Claude").inOrder()
        // Two Gemini profiles now: nothing more to offer.
        assertThat(repo.backupOffer()).isNull()
    }

    /** DSC-11: each answer's tokens add up per model; a free key costs nothing, a paid one is priced. */
    @Test fun usageCountsTokensAndPricesOnlyPaidKeys() = runTest {
        val gemini = AiRecipient.of(ProviderId.GEMINI, null)
        kit.consent.allowAi(gemini)
        kit.add("Gemini", "AQ.key")
        val run = kit.runner.run(TitleTask, "two eggs")
        assertThat(run).isInstanceOf(AiRun.Answered::class.java)

        val month = YearMonth.from(Instant.ofEpochMilli(kit.now).atZone(ZoneId.systemDefault()))
        val usage = repo.monthUsage(month).first()
        val lite = usage.models.single()
        assertThat(lite.answers).isEqualTo(1)
        assertThat(lite.inputTokens).isEqualTo(100)
        assertThat(lite.outputTokens).isEqualTo(20)
        assertThat(lite.costUsd).isEqualTo(0.0)
        assertThat(repo.profiles.first().single().usedToday).isEqualTo(1)
    }

    private object XorForTest : com.google.crypto.tink.Aead {
        override fun encrypt(plaintext: ByteArray, associatedData: ByteArray) = plaintext.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()

        override fun decrypt(ciphertext: ByteArray, associatedData: ByteArray) = encrypt(ciphertext, associatedData)
    }
}
