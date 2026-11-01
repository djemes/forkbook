package app.forkbook.ui.ai

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.datastore.core.DataStoreFactory
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.ai.AiProfileDraft
import app.forkbook.core.data.ai.AiProfileStatus
import app.forkbook.core.data.ai.ModelUsage
import app.forkbook.core.data.ai.MonthUsage
import app.forkbook.core.data.settings.AppSettingsSerializer
import app.forkbook.core.data.settings.ConsentRepository
import app.forkbook.core.data.settings.DevicePrefs
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.model.AiProfile
import app.forkbook.core.model.AiRecipient
import app.forkbook.core.model.ProviderId
import app.forkbook.core.model.TierLabel
import app.forkbook.core.network.ai.AiError
import app.forkbook.testAiRepository
import app.forkbook.ui.theme.ForkbookTheme
import com.google.common.truth.Truth.assertThat
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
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
import java.time.YearMonth
import java.util.UUID

/** Settings › AI services, the editor and the setup guide (SET-3), Forkcast's behavior on Forkbook's data. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class AiSettingsTest {

    @get:Rule val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val settings = SettingsRepository(DataStoreFactory.create(AppSettingsSerializer) { File(context.cacheDir, "settings-${UUID.randomUUID()}.json") })
    private val consent = ConsentRepository(DevicePrefs(context)) { 0L }

    /** A Gemini service that answers Test. */
    private val geminiOk = MockEngine {
        respond(
            """{"model":"gemini-3.5-flash-lite","status":"completed","steps":[{"type":"model_output","content":[{"type":"text","text":"ok"}]}]}""",
            HttpStatusCode.OK,
            headersOf(HttpHeaders.ContentType, "application/json"),
        )
    }

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun tearDown() = Dispatchers.resetMain()

    /** The view models write through Room and a mock network on their own threads: wait (in real time) for the result. */
    private suspend fun until(condition: suspend () -> Boolean) = withContext(Dispatchers.Default) {
        withTimeout(10_000) { while (!condition()) delay(10) }
    }

    private fun profile(id: String, name: String, provider: ProviderId = ProviderId.GEMINI, model: String = "gemini-3.5-flash-lite") =
        AiProfile(id, name, provider, model, null, TierLabel.FREE, 0, enabled = true, needsAttention = false, cooldownUntil = null)

    @Test fun theListShowsEachServiceWithItsRoleAndTest() {
        var tested: String? = null
        compose.setContent {
            ForkbookTheme {
                AiSettingsScreen(
                    state = AiSettingsUiState(
                        loaded = true,
                        profiles = listOf(AiProfileStatus(profile("p0", "Gemini 3.5 Flash-Lite"), hasKey = true, usedToday = 3)),
                        roles = listOf(ProfileRole.FIRST),
                        consents = mapOf("gemini" to 0L),
                    ),
                    onEvent = { if (it is AiSettingsEvent.Test) tested = it.id },
                    onBack = {},
                    onEditProfile = {},
                    onAddAi = {},
                )
            }
        }
        compose.onNodeWithText("Gemini 3.5 Flash-Lite").assertIsDisplayed()
        compose.onNodeWithText("Gemini (Google) · gemini-3.5-flash-lite").assertIsDisplayed()
        compose.onNodeWithText("Used first").assertIsDisplayed()
        compose.onNodeWithContentDescription("Number 1 in the order").assertIsDisplayed()
        compose.onNodeWithText("Used today: 3").assertIsDisplayed()
        compose.onNodeWithText("Test").performClick()
        assertThat(tested).isEqualTo("p0")
        // One service: no arrows and no order to explain.
        compose.onNodeWithContentDescription("Move Gemini 3.5 Flash-Lite up").assertDoesNotExist()
    }

    @Test fun aServiceNotAllowedYetOffersAllowInsteadOfSending() {
        var event: AiSettingsEvent? = null
        compose.setContent {
            ForkbookTheme {
                AiSettingsScreen(
                    state = AiSettingsUiState(
                        loaded = true,
                        profiles = listOf(AiProfileStatus(profile("p0", "Claude", ProviderId.CLAUDE, "claude-haiku-5-5"), hasKey = true, usedToday = 0)),
                        roles = listOf(ProfileRole.NOT_ALLOWED),
                    ),
                    onEvent = { event = it },
                    onBack = {},
                    onEditProfile = {},
                    onAddAi = {},
                )
            }
        }
        compose.onNodeWithText("Not allowed to receive recipes yet: skipped.").assertIsDisplayed()
        // Test asks for permission first (the sheet); nothing is tested.
        compose.onNodeWithText("Test").performClick()
        assertThat(event).isNull()
    }

    @Test fun thePermissionSheetSaysWhatIsSentAndWhatNeverIs() {
        var allowed = false
        compose.setContent { ForkbookTheme { AiConsentSheet(ProviderId.CLAUDE, null, onAllow = { allowed = true }, onNotNow = {}) } }
        compose.onNodeWithText("Allow Claude to receive recipes?").assertIsDisplayed()
        compose.onNodeWithText("Your weight, goals, age, sex, health data, and anything else about you.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("consent_allow").performScrollTo().performClick()
        assertThat(allowed).isTrue()
    }

    @Test fun usageUnderAdvancedShowsAnswersAndCost() {
        val usage = MonthUsage(YearMonth.of(2026, 11), listOf(ModelUsage("claude-haiku-5-5", ProviderId.CLAUDE, 4, 5, 12_000, 2_000, 0.0022)))
        compose.setContent {
            ForkbookTheme { AiSettingsScreen(AiSettingsUiState(loaded = true, usage = usage), onEvent = {}, onBack = {}, onEditProfile = {}, onAddAi = {}) }
        }
        compose.onNodeWithText("Advanced").performScrollTo().performClick()
        compose.onNodeWithText("4 answers", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("claude-haiku-5-5: 5 requests", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test fun movingAServiceChangesTheOrder() = runTest {
        val ai = testAiRepository(context, settings, consent)
        ai.saveProfile(AiProfileDraft(null, "A", ProviderId.GEMINI, "a", null, TierLabel.FREE), "k")
        ai.saveProfile(AiProfileDraft(null, "B", ProviderId.CLAUDE, "b", null, TierLabel.PAID), "k")
        val vm = AiSettingsViewModel(ai, settings, { 0L }, consent)
        until { ai.profilesNow().size == 2 }
        vm.onEvent(AiSettingsEvent.Move(1, 0))
        until { ai.profilesNow().minBy { it.order }.name == "B" }
        assertThat(ai.profilesNow().sortedBy { it.order }.map { it.name }).containsExactly("B", "A").inOrder()
    }

    @Test fun deletingOffersUndoWithTheKey() = runTest {
        val ai = testAiRepository(context, settings, consent)
        val id = ai.saveProfile(AiProfileDraft(null, "A", ProviderId.GEMINI, "a", null, TierLabel.FREE), "AQ.key")
        val vm = AiSettingsViewModel(ai, settings, { 0L }, consent)
        vm.onEvent(AiSettingsEvent.Delete(id))
        assertThat(vm.effects.first()).isEqualTo(AiSettingsEffect.Deleted("A"))
        assertThat(ai.profilesNow()).isEmpty()
        vm.onEvent(AiSettingsEvent.UndoDelete)
        until { ai.savedKey(id) != null }
        assertThat(ai.savedKey(id)).isEqualTo("AQ.key")
        assertThat(ai.profilesNow().single().id).isEqualTo(id)
    }

    @Test fun theEditorAsksPermissionBeforeItsFirstTest() = runTest {
        val ai = testAiRepository(context, settings, consent, geminiOk)
        val vm = AiProfileEditViewModel(ai, SavedStateHandle(), settings, { 0L }, consent)
        until { vm.state.value.loaded }
        vm.onEvent(AiProfileEditEvent.SetKey("AQ.some-key-0123456789abcdef"))
        vm.onEvent(AiProfileEditEvent.SaveAndTest)
        assertThat(vm.state.value.askPermissionFor).isEqualTo(AiProfileEditEvent.SaveAndTest)
        assertThat(ai.profilesNow()).isEmpty()

        vm.onEvent(AiProfileEditEvent.AllowAi)
        assertThat(consent.hasAiConsent(AiRecipient.of(ProviderId.GEMINI, null))).isTrue()
        until { vm.state.value.done || vm.state.value.test is TestState.Failed }
        assertThat(vm.state.value.test).isInstanceOf(TestState.Ok::class.java)
        assertThat(vm.state.value.done).isTrue()
        // A new service starts on the recommended model.
        assertThat(ai.profilesNow().single().model).isEqualTo("gemini-3.5-flash-lite")
    }

    @Test fun openAiCompatibleNeedsAUrlButNotAKey() = runTest {
        val vm = AiProfileEditViewModel(testAiRepository(context, settings, consent), SavedStateHandle(), settings, { 0L }, consent)
        until { vm.state.value.loaded }
        vm.onEvent(AiProfileEditEvent.SetProvider(ProviderId.OPENAI_COMPAT))
        vm.onEvent(AiProfileEditEvent.SetModel("llama"))
        vm.onEvent(AiProfileEditEvent.SetBaseUrl(""))
        assertThat(vm.state.value.canSave).isFalse()
        vm.onEvent(AiProfileEditEvent.SetBaseUrl("http://ollama.lan:11434"))
        assertThat(vm.state.value.canSave).isTrue()
        assertThat(vm.state.value.isCleartext).isTrue()
    }

    @Test fun theKeyGuideFollowsTheService() {
        var provider by mutableStateOf(ProviderId.CLAUDE)
        compose.setContent {
            ForkbookTheme { AiProfileEditScreen(state = AiProfileEditUiState(loaded = true, provider = provider, model = "m"), onEvent = {}, onBack = {}) }
        }
        compose.onNodeWithText("How to get an API key").performScrollTo().performClick()
        compose.onNodeWithText("Get a Claude API key").assertIsDisplayed()
        compose.onNodeWithText("Done").performClick()
        provider = ProviderId.GEMINI
        compose.onNodeWithText("How to get an API key").performScrollTo().performClick()
        compose.onNodeWithText("Get a Gemini API key").assertIsDisplayed()
    }

    @Test fun everyGuideLinkIsHttps() {
        val links = ProviderId.entries.flatMap { p -> keyGuide(p).let { g -> g.options.flatMap { o -> o.steps.mapNotNull { it.link } } + listOfNotNull(g.footerLink) } }
        assertThat(links).isNotEmpty()
        assertThat(links.filterNot { it.url.startsWith("https://") }).isEmpty()
    }

    // ---- The setup guide

    @Test fun theGuideAsksPermissionOnWhatThisMeansThenSetsUpFlashLiteWithFlashAsBackup() = runTest {
        val ai = testAiRepository(context, settings, consent, geminiOk)
        val vm = AiSetupViewModel(ai, settings, { 0L }, SavedStateHandle(), consent)
        vm.onEvent(AiSetupEvent.Choose(ProviderId.GEMINI))
        assertThat(vm.state.value.step).isEqualTo(SetupStep.ABOUT)
        assertThat(vm.state.value.allowed).isFalse()
        vm.onEvent(AiSetupEvent.AllowAndNext)
        assertThat(vm.state.value.step).isEqualTo(SetupStep.GET_KEY)
        vm.onEvent(AiSetupEvent.Next)
        // A pasted key that looks right is checked at once.
        vm.onEvent(AiSetupEvent.Pasted("  AIza" + "SyFAKE-test-key-not-real-0123456789​ "))
        until { !vm.state.value.checking }
        assertThat(vm.state.value.step).isEqualTo(SetupStep.DONE)
        assertThat(vm.state.value.outcome).isEqualTo(SetupOutcome.WORKS)
        assertThat(vm.state.value.backupName).isEqualTo("Gemini 3.8 Flash")
        val services = ai.profilesNow().sortedBy { it.order }
        assertThat(services.map { it.model }).containsExactly("gemini-3.5-flash-lite", "gemini-3.8-flash").inOrder()
        assertThat(services.all { it.tierLabel == TierLabel.FREE }).isTrue()
        // Cleaned before it was saved, and both use it.
        assertThat(ai.savedKey(services[1].id)).isEqualTo("AIza" + "SyFAKE-test-key-not-real-0123456789")
        assertThat(vm.state.value.key).isEmpty()
    }

    @Test fun aRejectedKeyIsNeverSaved() = runTest {
        val rejecting = MockEngine {
            respond("""{"error":{"code":401,"status":"UNAUTHENTICATED"}}""", HttpStatusCode.Unauthorized, headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val ai = testAiRepository(context, settings, consent, rejecting)
        consent.allowAi("gemini")
        val vm = AiSetupViewModel(ai, settings, { 0L }, SavedStateHandle(), consent)
        vm.onEvent(AiSetupEvent.Choose(ProviderId.GEMINI))
        vm.onEvent(AiSetupEvent.Next)
        vm.onEvent(AiSetupEvent.Next)
        vm.onEvent(AiSetupEvent.Pasted("AQ.bad-key-0123456789abcdefgh"))
        until { !vm.state.value.checking }
        assertThat(vm.state.value.error).isInstanceOf(AiError.InvalidKey::class.java)
        assertThat(vm.state.value.canSaveAnyway).isFalse()
        assertThat(ai.profilesNow()).isEmpty()
    }

    @Test fun theGuidesFirstStepOffersBothServicesAndTheExpertPath() {
        var chosen: ProviderId? = null
        var advanced = false
        compose.setContent {
            ForkbookTheme { AiSetupScreen(AiSetupUiState(), onEvent = { if (it is AiSetupEvent.Choose) chosen = it.provider }, onClose = {}, onAdvanced = { advanced = true }) }
        }
        compose.onNodeWithText("Step 1 of 5", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Recommended for most people").assertIsDisplayed()
        compose.onNodeWithText("Gemini, free").performClick()
        assertThat(chosen).isEqualTo(ProviderId.GEMINI)
        compose.onNodeWithText("Advanced: OpenAI-compatible").performScrollTo().performClick()
        compose.onNodeWithText("Set up manually").performScrollTo().performClick()
        assertThat(advanced).isTrue()
    }
}
