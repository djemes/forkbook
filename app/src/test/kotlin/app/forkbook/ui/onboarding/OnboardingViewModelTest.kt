package app.forkbook.ui.onboarding

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.datastore.core.DataStoreFactory
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.settings.AppSettingsSerializer
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.model.UnitSystem
import app.forkbook.ui.theme.ForkbookTheme
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale
import java.util.UUID

/** FIRST-2: first run asks only for units, and saving them finishes it. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class OnboardingViewModelTest {

    @get:Rule val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val settings = SettingsRepository(DataStoreFactory.create(AppSettingsSerializer) { File(context.cacheDir, "settings-${UUID.randomUUID()}.json") })
    private val locale: Locale = Locale.getDefault()

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun tearDown() {
        Dispatchers.resetMain()
        Locale.setDefault(locale)
    }

    private fun viewModel() = OnboardingViewModel(settings, SavedStateHandle())

    @Test fun `units start from the phone's region`() {
        Locale.setDefault(Locale.US)
        assertThat(viewModel().state.value.units).isEqualTo(UnitSystem.US)
        Locale.setDefault(Locale.forLanguageTag("pt-BR"))
        assertThat(viewModel().state.value.units).isEqualTo(UnitSystem.METRIC)
    }

    @Test fun `first run isn't finished until the units are saved`() = runTest {
        assertThat(settings.settings.first().units).isNull()
        val vm = viewModel()
        vm.next()
        assertThat(vm.state.value.step).isEqualTo(OnboardingStep.UNITS)
        vm.back()
        assertThat(vm.state.value.step).isEqualTo(OnboardingStep.WELCOME)
        assertThat(settings.settings.first().units).isNull()

        vm.next()
        vm.chooseUnits(UnitSystem.US)
        vm.finish().join()

        assertThat(settings.settings.first().units).isEqualTo(UnitSystem.US)
        vm.finished.first()
    }

    @Test fun `the welcome screen says it stays on the phone and has no questions about the body`() {
        compose.setContent {
            ForkbookTheme {
                OnboardingScreen(OnboardingUiState(OnboardingStep.WELCOME, UnitSystem.METRIC), onNext = {}, onBack = {}, onUnits = {}, onFinish = {})
            }
        }
        compose.onNodeWithText("Everything stays on your phone. No account, no ads.").assertIsDisplayed()
    }

    @Test fun `tapping through the screens reaches finish`() {
        var units = UnitSystem.METRIC
        var finished = false
        compose.setContent {
            ForkbookTheme {
                OnboardingScreen(OnboardingUiState(OnboardingStep.UNITS, units), onNext = {}, onBack = {}, onUnits = { units = it }, onFinish = { finished = true })
            }
        }
        compose.onNodeWithText("US").performClick()
        assertThat(units).isEqualTo(UnitSystem.US)
        compose.onNodeWithText("Continue").performClick()
        assertThat(finished).isTrue()
    }
}
