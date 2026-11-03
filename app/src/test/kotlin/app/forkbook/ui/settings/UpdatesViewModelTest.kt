package app.forkbook.ui.settings

import androidx.datastore.core.DataStoreFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.settings.AppSettingsSerializer
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.data.update.Download
import app.forkbook.core.data.update.UpdateCheck
import app.forkbook.core.data.update.UpdateRepository
import app.forkbook.core.network.update.Release
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/** Opening Updates checks right away, once per visit, as in Forkcast. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class UpdatesViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private class CountingUpdates : UpdateRepository {
        var checks = 0
        override val hasToken = MutableStateFlow(false)
        override suspend fun savedToken(): String? = null
        override suspend fun setToken(token: String?) = Unit
        override suspend fun check(currentVersionName: String, includeBetas: Boolean): UpdateCheck {
            checks++
            return UpdateCheck.UpToDate("v9.9.9")
        }
        override suspend fun download(release: Release, progress: (Long, Long) -> Unit): Download = error("unused")
    }

    @Test fun openingThePageChecksOnce() = runTest(dispatcher) {
        val updates = CountingUpdates()
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        // On the test's scheduler, so advanceUntilIdle also waits for the settings file the check reads.
        val settings = SettingsRepository(
            DataStoreFactory.create(AppSettingsSerializer, scope = backgroundScope) { File(context.cacheDir, "settings-${UUID.randomUUID()}.json") },
        )
        val vm = UpdatesViewModel(context, updates, settings)
        vm.checkOnOpen()
        dispatcher.scheduler.advanceUntilIdle()
        assertThat(updates.checks).isEqualTo(1)
        assertThat(vm.ui.value).isEqualTo(UpdateUi.Result(UpdateCheck.UpToDate("v9.9.9")))
        // Coming back to the page (a rotation, say) doesn't check again; the button still does.
        vm.checkOnOpen()
        dispatcher.scheduler.advanceUntilIdle()
        assertThat(updates.checks).isEqualTo(1)
        vm.check()
        dispatcher.scheduler.advanceUntilIdle()
        assertThat(updates.checks).isEqualTo(2)
    }
}
