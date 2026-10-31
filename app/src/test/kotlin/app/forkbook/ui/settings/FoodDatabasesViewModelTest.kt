package app.forkbook.ui.settings

import android.content.Context
import androidx.datastore.core.DataStoreFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import app.forkbook.core.data.secrets.SecretName
import app.forkbook.core.data.secrets.SecretStore
import app.forkbook.core.data.settings.AppSettingsSerializer
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.network.UsdaClient
import com.google.common.truth.Truth.assertThat
import com.google.crypto.tink.Aead
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class FoodDatabasesViewModelTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    /** The Keystore isn't there on the JVM; the store's own encryption is checked in `:core:data`. */
    private object PlainAead : Aead {
        override fun encrypt(plaintext: ByteArray, associatedData: ByteArray) = plaintext
        override fun decrypt(ciphertext: ByteArray, associatedData: ByteArray) = ciphertext
    }

    private val secrets = SecretStore(File(context.cacheDir, "secrets-${UUID.randomUUID()}.bin"), { PlainAead }, Dispatchers.Unconfined)
    private val settings = SettingsRepository(DataStoreFactory.create(AppSettingsSerializer) { File(context.cacheDir, "settings-${UUID.randomUUID()}.json") })
    private var usdaStatus = HttpStatusCode.OK
    private var keysSent = emptyList<String?>()

    private fun viewModel(): FoodDatabasesViewModel {
        val http = HttpClient(
            MockEngine { request ->
                keysSent = keysSent + request.headers["X-Api-Key"]
                respond("[]", usdaStatus)
            },
        )
        return FoodDatabasesViewModel(settings, secrets, UsdaClient(http) { null })
    }

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun tearDown() = Dispatchers.resetMain()

    private suspend fun ReceiveTurbine<FoodDatabasesUiState>.await(predicate: (FoodDatabasesUiState) -> Boolean): FoodDatabasesUiState {
        while (true) {
            val state = awaitItem()
            if (predicate(state)) return state
        }
    }

    @Test fun `a saved key shows only its last characters, and Remove takes it away`() = runTest {
        val vm = viewModel()
        vm.state.test {
            vm.setUsdaKey("  abcdefgh1234  ").join()
            assertThat(await { it.usdaKeyEnding != null }.usdaKeyEnding).isEqualTo("1234")
            assertThat(secrets.get(SecretName.USDA_API_KEY)).isEqualTo("abcdefgh1234")

            vm.setUsdaKey(null).join()
            await { it.usdaKeyEnding == null }
            assertThat(secrets.get(SecretName.USDA_API_KEY)).isNull()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `each key is kept apart`() = runTest {
        val vm = viewModel()
        vm.state.test {
            vm.setYoutubeKey("youtubekey").join()
            val state = await { it.youtubeKeyEnding != null }
            assertThat(state.youtubeKeyEnding).isEqualTo("ekey")
            assertThat(state.usdaKeyEnding).isNull()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `the switches are stored`() = runTest {
        val vm = viewModel()
        vm.state.test {
            vm.setUsdaOnline(false).join()
            assertThat(await { !it.settings.usdaOnline }.settings.openFoodFacts).isTrue()
            vm.setOpenFoodFacts(false).join()
            await { !it.settings.openFoodFacts }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `Test sends the saved key and reports what USDA said`() = runTest {
        val vm = viewModel()
        vm.state.test {
            vm.setUsdaKey("savedkey").join()
            vm.testUsdaKey().join()
            await { it.usdaTest == KeyTest.OK }
            assertThat(keysSent).containsExactly("savedkey")

            usdaStatus = HttpStatusCode.Forbidden
            vm.testUsdaKey().join()
            await { it.usdaTest == KeyTest.REJECTED }

            vm.setUsdaKey("newkey").join()
            await { it.usdaTest == KeyTest.NONE }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `Test without a saved key asks nobody`() = runTest {
        viewModel().testUsdaKey().join()
        assertThat(keysSent).isEmpty()
    }
}
