package app.forkbook.core.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.settings.ConsentRepository
import app.forkbook.core.data.settings.DevicePrefs
import app.forkbook.core.model.AgreementAcceptance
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

    @Test fun thePhoneOnlyFileIsTheOneTheBackupRulesExclude() {
        assertThat(DevicePrefs.FILE).isEqualTo("device")
    }
}
