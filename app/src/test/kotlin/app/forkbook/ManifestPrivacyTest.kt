package app.forkbook

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.ui.legal.LegalTexts
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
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

    /**
     * CLAUDE.md rule 5: ML Kit's usage logs have nowhere to go, as in Forkcast. The scheduler stays (JobScheduler
     * rejects jobs for undeclared services); finding it also proves the merged manifest is the one being checked.
     */
    @Test fun mlKitHasNoTelemetryBackend() {
        val discovery = ComponentName(context, "com.google.android.datatransport.runtime.backends.TransportBackendDiscovery")
        assertThrows(PackageManager.NameNotFoundException::class.java) { context.packageManager.getServiceInfo(discovery, PackageManager.GET_META_DATA) }
        val scheduler = ComponentName(context, "com.google.android.datatransport.runtime.scheduling.jobscheduling.JobInfoSchedulerService")
        context.packageManager.getServiceInfo(scheduler, 0)
    }

    /** A PDF can be shared to Forkbook (IMP-8). */
    @Test fun pdfsCanBeShared() {
        val share = android.content.Intent(android.content.Intent.ACTION_SEND).setType("application/pdf").setPackage(context.packageName)
        assertThat(context.packageManager.queryIntentActivities(share, 0).map { it.activityInfo.name }).contains(ShareActivity::class.java.name)
    }

    /** CLAUDE.md rule 9: Forkcast writes nutrition, so Forkbook never does. */
    @Test fun nothingWritesToHealthConnect() {
        assertThat(requested().filter { it.startsWith("android.permission.health.WRITE_") }).isEmpty()
    }

    /**
     * Android has to allow plain http for a user's own AI server to be reached at all; the clients refuse it everywhere
     * else (`HttpsOnlyTest`). Without this file the service's page offered an address that could never work (1.0).
     */
    @Test fun aUsersOwnServerMayUseHttp() {
        val manifest = java.io.File("src/main/AndroidManifest.xml").readText()
        val config = java.io.File("src/main/res/xml/network_security_config.xml").readText()
        assertThat(manifest).contains("android:networkSecurityConfig=\"@xml/network_security_config\"")
        assertThat(config).contains("cleartextTrafficPermitted=\"true\"")
    }
}
