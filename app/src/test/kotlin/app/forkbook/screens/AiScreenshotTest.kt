package app.forkbook.screens

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ActivityScenario
import app.forkbook.core.data.ai.AiProfileStatus
import app.forkbook.core.data.ai.BackupOffer
import app.forkbook.core.data.ai.ModelUsage
import app.forkbook.core.data.ai.MonthUsage
import app.forkbook.core.data.settings.CheckFailure
import app.forkbook.core.data.settings.ProfileCheck
import app.forkbook.core.model.AiProfile
import app.forkbook.core.model.ProviderId
import app.forkbook.core.model.TierLabel
import app.forkbook.core.network.ai.AiError
import app.forkbook.core.network.ai.ConnectionReport
import app.forkbook.core.network.ai.ProviderReply
import app.forkbook.ui.ai.AiConsentPage
import app.forkbook.ui.ai.AiOptionalPage
import app.forkbook.ui.ai.AiProfileEditScreen
import app.forkbook.ui.ai.AiProfileEditUiState
import app.forkbook.ui.ai.AiSettingsScreen
import app.forkbook.ui.ai.AiSettingsUiState
import app.forkbook.ui.ai.AiSetupScreen
import app.forkbook.ui.ai.AiSetupUiState
import app.forkbook.ui.ai.ProfileRole
import app.forkbook.ui.ai.SetupOutcome
import app.forkbook.ui.ai.SetupStep
import app.forkbook.ui.ai.TestState
import app.forkbook.ui.theme.ForkbookTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.YearMonth
import java.util.TimeZone

/** Settings › AI services, its editor and the setup guide (Phase 5.1), on every size and theme, like ScreensScreenshotTest. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class AiScreenshotTest(private val size: ScreensScreenshotTest.ScreenSize, private val night: Boolean) {

    @get:Rule val compose = createEmptyComposeRule()

    // Times on the cards ("Paused until…", "last test passed…") read the same on every machine.
    private val zone: TimeZone = TimeZone.getDefault()

    @Before fun utc() = TimeZone.setDefault(TimeZone.getTimeZone("UTC"))

    @After fun restoreZone() = TimeZone.setDefault(zone)

    private val name get() = "${size.name.lowercase()}_${if (night) "dark" else "light"}"

    private fun capture(file: String, fontScale: Float = 1f, content: @Composable () -> Unit) {
        RuntimeEnvironment.setQualifiers("${size.window}-${if (night) "night" else "notnight"}-${size.density}")
        if (fontScale != 1f) RuntimeEnvironment.setFontScale(fontScale)
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { it.setContent { ForkbookTheme(darkTheme = night) { content() } } }
            compose.waitForIdle()
            compose.onRoot().captureRoboImage("src/test/screenshots/screens/${file}.png")
        }
        if (fontScale != 1f) RuntimeEnvironment.setFontScale(1f)
    }

    private fun profile(id: String, name: String, provider: ProviderId, model: String, order: Int, cooldown: Long? = null) =
        AiProfile(id, name, provider, model, null, TierLabel.FREE, order, enabled = true, needsAttention = false, cooldownUntil = cooldown)

    private val services = AiSettingsUiState(
        loaded = true,
        profiles = listOf(
            AiProfileStatus(profile("a", "Gemini 3.5 Flash-Lite", ProviderId.GEMINI, "gemini-3.5-flash-lite", 0, cooldown = PAUSED_UNTIL), true, 12),
            AiProfileStatus(profile("b", "Gemini 3.8 Flash", ProviderId.GEMINI, "gemini-3.8-flash", 1), true, 3),
            AiProfileStatus(profile("c", "Claude Haiku 5.5", ProviderId.CLAUDE, "claude-haiku-5-5", 2), true, 0),
        ),
        roles = listOf(ProfileRole.PAUSED, ProfileRole.FIRST, ProfileRole.NOT_ALLOWED),
        settings = app.forkbook.core.data.settings.AiSettings(
            lastChecks = mapOf(
                "a" to ProfileCheck(ok = true, atMillis = CHECKED_AT, latencyMs = 900),
                "b" to ProfileCheck(ok = false, atMillis = CHECKED_AT, failure = CheckFailure.QUOTA),
            ),
        ),
        usage = MonthUsage(YearMonth.of(2026, 11), listOf(ModelUsage("gemini-3.5-flash-lite", ProviderId.GEMINI, 14, 15, 41_000, 9_000, 0.0))),
        consents = mapOf("gemini" to CHECKED_AT),
    )

    @Test fun aiServices() = capture("${name}_ai_services") { AiSettingsScreen(services, {}, {}, {}, {}) }

    @Test fun aiServicesEmpty() = capture("${name}_ai_services_empty") {
        AiSettingsScreen(
            AiSettingsUiState(loaded = true, backupOffer = null),
            {}, {}, {}, {},
        )
    }

    @Test fun aiServicesBackupOffer() = capture("${name}_ai_services_backup") {
        AiSettingsScreen(
            AiSettingsUiState(
                loaded = true,
                profiles = listOf(AiProfileStatus(profile("a", "Gemini 3.5 Flash-Lite", ProviderId.GEMINI, "gemini-3.5-flash-lite", 0), true, 1)),
                roles = listOf(ProfileRole.FIRST),
                settings = app.forkbook.core.data.settings.AiSettings(lastChecks = mapOf("a" to ProfileCheck(ok = true, atMillis = CHECKED_AT))),
                backupOffer = BackupOffer("a", "Gemini 3.5 Flash-Lite", "gemini-3.8-flash", "Gemini 3.8 Flash"),
                consents = mapOf("gemini" to CHECKED_AT),
            ),
            {}, {}, {}, {},
        )
    }

    @Test fun setupChoose() = capture("${name}_ai_setup_choose") { AiSetupScreen(AiSetupUiState(), {}, {}, {}) }

    @Test fun setupAbout() = capture("${name}_ai_setup_about") { AiSetupScreen(AiSetupUiState(step = SetupStep.ABOUT), {}, {}, {}) }

    @Test fun setupKey() = capture("${name}_ai_setup_key") { AiSetupScreen(AiSetupUiState(step = SetupStep.GET_KEY, provider = ProviderId.CLAUDE), {}, {}, {}) }

    @Test fun setupPasteRejected() = capture("${name}_ai_setup_rejected") {
        AiSetupScreen(
            AiSetupUiState(
                step = SetupStep.PASTE,
                key = "AQ.Ab8RN6Kq-example-key",
                error = AiError.InvalidKey(reply = ProviderReply(401, "API_KEY_INVALID", "API key not valid. Please pass a valid API key.")),
            ),
            {}, {}, {},
        )
    }

    @Test fun setupDone() = capture("${name}_ai_setup_done") {
        AiSetupScreen(
            AiSetupUiState(step = SetupStep.DONE, outcome = SetupOutcome.WORKS, modelName = "Gemini 3.5 Flash-Lite", backupName = "Gemini 3.8 Flash"),
            {}, {}, {},
        )
    }

    @Test fun editor() = capture("${name}_ai_editor") {
        AiProfileEditScreen(
            AiProfileEditUiState(
                loaded = true,
                isNew = false,
                provider = ProviderId.OPENAI_COMPAT,
                name = "Home server",
                model = "llama-4",
                baseUrl = "http://192.168.1.10:11434",
                test = TestState.Ok(ConnectionReport("llama-4", 640)),
            ),
            {}, {},
        )
    }

    @Test fun consentPage() = capture("${name}_ai_consent") { AiConsentPage(ProviderId.GEMINI, null, {}, {}) }

    @Test fun optional() = capture("${name}_ai_optional") { AiOptionalPage(off = false, onSetUp = {}, onTurnOn = {}, onNotNow = {}) }

    @Test fun largeText() {
        if (size != ScreensScreenshotTest.ScreenSize.PHONE) return
        capture("${name}_ai_services_font200", fontScale = 2f) { AiSettingsScreen(services, {}, {}, {}, {}) }
        capture("${name}_ai_setup_about_font200", fontScale = 2f) { AiSetupScreen(AiSetupUiState(step = SetupStep.ABOUT), {}, {}, {}) }
    }

    companion object {
        /** 2026-11-01 09:30 UTC and 14:00 UTC. */
        private const val CHECKED_AT = 1_793_525_400_000L
        private const val PAUSED_UNTIL = 1_793_541_600_000L

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} night={1}")
        fun params(): List<Array<Any>> = ScreensScreenshotTest.params()
    }
}
