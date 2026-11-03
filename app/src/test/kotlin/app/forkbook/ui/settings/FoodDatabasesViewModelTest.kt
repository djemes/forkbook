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
import app.forkbook.core.network.FoodApiError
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
import java.io.IOException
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
    private var offline = false
    private var keysSent = emptyList<String?>()

    private fun viewModel(): FoodDatabasesViewModel {
        val http = HttpClient(
            MockEngine { request ->
                keysSent = keysSent + request.headers["X-Api-Key"]
                if (offline) throw IOException("no route")
                respond("[]", usdaStatus)
            },
        )
        return FoodDatabasesViewModel(settings, secrets, UsdaClient(http) { null }, app.forkbook.testing.FakeMissingKeysRepository())
    }

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun tearDown() = Dispatchers.resetMain()

    private suspend fun ReceiveTurbine<FoodDatabasesUiState>.await(predicate: (FoodDatabasesUiState) -> Boolean): FoodDatabasesUiState {
        while (true) {
            val state = awaitItem()
            if (predicate(state)) return state
        }
    }

    @Test fun `a key USDA accepts is saved, masked, and Remove takes it away`() = runTest {
        val vm = viewModel()
        vm.state.test {
            vm.saveUsdaKey("  abcdefghijkl1234  ").join()
            val state = await { it.usdaKey != null && it.check == UsdaKeyCheck.Saved(checked = true) }
            assertThat(state.usdaKey?.masked).endsWith("1234")
            assertThat(state.usdaKey.toString()).doesNotContain("1234")
            assertThat(keysSent).containsExactly("abcdefghijkl1234")
            assertThat(secrets.get(SecretName.USDA_API_KEY)).isEqualTo("abcdefghijkl1234")

            vm.removeUsdaKey().join()
            await { it.usdaKey == null }
            assertThat(secrets.get(SecretName.USDA_API_KEY)).isNull()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `a rejected key isn't saved and offers no Save anyway`() = runTest {
        usdaStatus = HttpStatusCode.Forbidden
        val vm = viewModel()
        vm.state.test {
            vm.saveUsdaKey("rejectedkey").join()
            val failed = await { it.check is UsdaKeyCheck.Failed }.check as UsdaKeyCheck.Failed
            assertThat(failed.error).isInstanceOf(FoodApiError.InvalidKey::class.java)
            assertThat(failed.canSaveAnyway).isFalse()
            assertThat(secrets.get(SecretName.USDA_API_KEY)).isNull()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `with no connection the key can be saved anyway`() = runTest {
        offline = true
        val vm = viewModel()
        vm.state.test {
            vm.saveUsdaKey("unchecked-key").join()
            val failed = await { it.check is UsdaKeyCheck.Failed }.check as UsdaKeyCheck.Failed
            assertThat(failed.canSaveAnyway).isTrue()
            assertThat(secrets.get(SecretName.USDA_API_KEY)).isNull()

            vm.saveAnyway().join()
            // Saved, but nobody can say the key works.
            assertThat(await { it.usdaKey != null }.check).isEqualTo(UsdaKeyCheck.Saved(checked = false))
            assertThat(secrets.get(SecretName.USDA_API_KEY)).isEqualTo("unchecked-key")
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `a busy server still means the key works`() = runTest {
        usdaStatus = HttpStatusCode.TooManyRequests
        val vm = viewModel()
        vm.state.test {
            vm.saveUsdaKey("goodkey").join()
            await { it.check == UsdaKeyCheck.Saved(checked = true) }
            assertThat(secrets.get(SecretName.USDA_API_KEY)).isEqualTo("goodkey")
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `each key is kept apart`() = runTest {
        val vm = viewModel()
        vm.state.test {
            vm.setYoutubeKey("youtubekey").join()
            val state = await { it.youtubeKey != null }
            assertThat(state.youtubeKey?.reveal()).isEqualTo("youtubekey")
            assertThat(state.usdaKey).isNull()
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
}
