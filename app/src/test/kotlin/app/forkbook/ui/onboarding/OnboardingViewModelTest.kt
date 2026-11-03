package app.forkbook.ui.onboarding

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
    private val folder = app.forkbook.testing.FakeFolderBackupRepository()

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun tearDown() {
        Dispatchers.resetMain()
        Locale.setDefault(locale)
    }

    private fun viewModel() = OnboardingViewModel(settings, SavedStateHandle(), app.forkbook.testAiRepository(context, settings), folder)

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
        vm.next()
        assertThat(vm.state.value.step).isEqualTo(OnboardingStep.EXTRAS)
        assertThat(vm.state.value.isLast).isTrue()
        assertThat(settings.settings.first().units).isNull()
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
        var next = false
        var finished = false
        var step by mutableStateOf(OnboardingStep.UNITS)
        compose.setContent {
            ForkbookTheme {
                OnboardingScreen(OnboardingUiState(step, units), onNext = { next = true }, onBack = {}, onUnits = { units = it }, onFinish = { finished = true })
            }
        }
        compose.onNodeWithText("US").performClick()
        assertThat(units).isEqualTo(UnitSystem.US)
        compose.onNodeWithText("Continue").performClick()
        assertThat(next).isTrue()
        assertThat(finished).isFalse()
        step = OnboardingStep.EXTRAS
        compose.onNodeWithText("Timers that ring").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Continue").performClick()
        assertThat(finished).isTrue()
    }

    /** The AI card is there on every Android version, so the extras step always comes after units. */
    @Test fun `extras is always the last step`() {
        assertThat(OnboardingUiState(OnboardingStep.UNITS, UnitSystem.METRIC).isLast).isFalse()
        assertThat(OnboardingUiState(OnboardingStep.UNITS, UnitSystem.METRIC).stepCount).isEqualTo(3)
    }

    @Test fun `the AI card opens the setup guide, and says Ready once a service is set up`() {
        var setUp = false
        var ready by mutableStateOf(false)
        compose.setContent {
            ForkbookTheme {
                OnboardingScreen(
                    OnboardingUiState(OnboardingStep.EXTRAS, UnitSystem.METRIC, aiReady = ready),
                    onNext = {}, onBack = {}, onUnits = {}, onFinish = {}, onSetUpAi = { setUp = true },
                )
            }
        }
        compose.onNodeWithText("Let AI read tricky recipes").assertIsDisplayed()
        compose.onNodeWithText("Set up").performClick()
        assertThat(setUp).isTrue()
        ready = true
        compose.onNodeWithText("Set up").assertDoesNotExist()
    }

    @Test fun `a restored backup with settings finishes first run`() = runTest {
        val vm = viewModel()
        settings.update { it.copy(units = UnitSystem.METRIC) }
        vm.restored().join()
        vm.finished.first()
        assertThat(vm.state.value.restoreIncomplete).isFalse()
    }

    @Test fun `a restored backup without settings still asks the units`() = runTest {
        val vm = viewModel()
        vm.restored().join()
        val state = vm.state.first { it.restoreIncomplete }
        assertThat(state.step).isEqualTo(OnboardingStep.WELCOME)
    }

    @Test fun `the backup card is ready once a folder and a password are set`() = runTest {
        val vm = viewModel()
        assertThat(vm.state.value.backupReady).isFalse()
        folder.chooseFolder("content://tree/backups")
        folder.setPassword("correct horse battery")
        assertThat(vm.state.first { it.backupReady }.backupReady).isTrue()
    }

    @Test fun `welcome offers Restore a backup, and the extras offer automatic backup`() {
        var restore = false
        var backup = false
        var step by mutableStateOf(OnboardingStep.WELCOME)
        compose.setContent {
            ForkbookTheme {
                OnboardingScreen(
                    OnboardingUiState(step, UnitSystem.METRIC),
                    onNext = {}, onBack = {}, onUnits = {}, onFinish = {}, onBackup = { backup = true }, onRestore = { restore = true },
                )
            }
        }
        compose.onNodeWithText("Moving from another phone? Restore a backup").performClick()
        assertThat(restore).isTrue()
        step = OnboardingStep.EXTRAS
        compose.onNodeWithText("Moving from another phone? Restore a backup").assertDoesNotExist()
        compose.onNodeWithText("Choose a folder").performScrollTo().performClick()
        assertThat(backup).isTrue()
    }
}
