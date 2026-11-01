package app.forkbook

import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.ui.legal.LegalTexts
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith

/** Merged-manifest checks: the privacy policy explains every permission (LEGAL-2), and nothing writes to Health Connect. */
@RunWith(AndroidJUnit4::class)
class ManifestPrivacyTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    /** AndroidX's own signature permission for its receivers isn't something the user is asked for. */
    private fun requested(): List<String> = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        .requestedPermissions.orEmpty()
        .filterNot { it == "${context.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION" }

    /** The merged manifest asks for exactly what the policy's permissions list names. */
    @Test fun privacyPolicyExplainsEveryPermission() {
        // SCHEDULE_EXACT_ALARM is declared for Android 12 only, so at this test's Android level it isn't requested.
        val named = LegalTexts.permissions.values.flatten() - "android.permission.SCHEDULE_EXACT_ALARM"
        assertThat(named).containsExactlyElementsIn(requested())
    }

    /** CLAUDE.md rule 9: Forkcast writes nutrition, so Forkbook never does. */
    @Test fun nothingWritesToHealthConnect() {
        assertThat(requested().filter { it.startsWith("android.permission.health.WRITE_") }).isEmpty()
    }
}
