package app.forkbook.core.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.settings.ConsentRepository
import app.forkbook.core.data.settings.DevicePrefs
import app.forkbook.core.model.AgreementAcceptance
import app.forkbook.core.model.AiRecipient
import app.forkbook.core.model.ProviderId
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ConsentRepositoryTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun anAcceptedAgreementSurvivesARestart() = runBlocking {
        assertThat(ConsentRepository(DevicePrefs(context), { 0L }).agreement.first()).isNull()

        ConsentRepository(DevicePrefs(context), { 123L }).acceptAgreement(1, "1.0.0")

        // A new DevicePrefs reads the file, as the next launch does.
        assertThat(ConsentRepository(DevicePrefs(context), { 0L }).agreement.first())
            .isEqualTo(AgreementAcceptance(1, 123L, "1.0.0"))
    }

    /** As in Forkcast: per recipient, kept across restarts, and each can be taken back on its own. */
    @Test fun aiPermissionIsPerRecipientAndCanBeTakenBack() {
        val repo = ConsentRepository(DevicePrefs(context)) { 42L }
        val gemini = AiRecipient.of(ProviderId.GEMINI, null)
        val openRouter = AiRecipient.of(ProviderId.OPENAI_COMPAT, "https://OpenRouter.ai/api")
        repo.allowAi(gemini)
        repo.allowAi(openRouter)
        val again = ConsentRepository(DevicePrefs(context)) { 0L }
        assertThat(runBlocking { again.aiConsents.first() }).containsExactly(gemini, 42L, "openai:openrouter.ai", 42L)
        assertThat(again.hasAiConsent(AiRecipient.of(ProviderId.OPENAI_COMPAT, "http://192.168.1.20:11434"))).isFalse()
        again.revokeAi(gemini)
        assertThat(ConsentRepository(DevicePrefs(context)) { 0L }.hasAiConsent(gemini)).isFalse()
        assertThat(again.hasAiConsent(openRouter)).isTrue()
        // The agreement is untouched by AI permissions.
        assertThat(runBlocking { again.agreement.first() }).isNull()
    }

    @Test fun thePhoneOnlyFileIsTheOneTheBackupRulesExclude() {
        assertThat(DevicePrefs.FILE).isEqualTo("device")
    }
}
