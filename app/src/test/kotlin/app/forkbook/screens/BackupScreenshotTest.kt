package app.forkbook.screens

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ActivityScenario
import app.forkbook.core.data.backup.BackupCounts
import app.forkbook.core.data.backup.BackupPreview
import app.forkbook.core.data.settings.LastBackup
import androidx.compose.runtime.remember
import app.forkbook.core.data.backup.folder.BackupNotice
import app.forkbook.core.data.backup.folder.FolderStatus
import app.forkbook.core.data.secrets.MissingKey
import app.forkbook.core.data.secrets.MissingKeysRepository
import app.forkbook.core.model.BackupSettings
import app.forkbook.core.model.LibraryQuery
import app.forkbook.ui.backup.AutoBackupActions
import app.forkbook.ui.backup.AutoBackupSection
import app.forkbook.ui.backup.AutoBackupUiState
import app.forkbook.ui.backup.BackupDialog
import app.forkbook.ui.library.LibraryActions
import app.forkbook.ui.library.LibraryNoticeCards
import app.forkbook.ui.library.LibraryNotices
import app.forkbook.ui.library.LibraryScreen
import app.forkbook.ui.library.LibraryUiState
import app.forkbook.ui.library.NoticeActions
import app.forkbook.ui.backup.BackupPasswordSection
import app.forkbook.ui.backup.BackupScreen
import app.forkbook.ui.backup.BackupUiState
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
import java.time.Instant
import java.util.TimeZone

/**
 * Phase 7.2 and 7.3: Settings › Backup & data with automatic backup, the restore preview, and the Library's cards. The new password dialog isn't captured: like
 * ServingsSliderTest's, a dialog with text fields never lets Compose go idle here (planning/PROGRESS.md).
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class BackupScreenshotTest(private val size: ScreensScreenshotTest.ScreenSize, private val night: Boolean) {

    @get:Rule val compose = createEmptyComposeRule()

    /** Times are shown in the phone's zone: UTC here, so the pictures match on every machine. */
    private val zone: TimeZone = TimeZone.getDefault()

    @Before fun utc() = TimeZone.setDefault(TimeZone.getTimeZone("UTC"))

    @After fun restoreZone() = TimeZone.setDefault(zone)

    private val name get() = "${size.name.lowercase()}_${if (night) "dark" else "light"}"
    private val phone get() = size == ScreensScreenshotTest.ScreenSize.PHONE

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

    /** A fixed time, so the "Last backup" line doesn't change from run to run. */
    private val last = LastBackup(Instant.parse("2026-10-29T03:00:00Z").toEpochMilli(), "2026-10-29_0300_forkbook-backup.forkbook", null, 1_843_200)

    /** A folder chosen, automatic backup on, Balanced. */
    private val auto = AutoBackupUiState(
        FolderStatus("content://tree/1", "Forkbook backups", BackupSettings(days = setOf(1, 4)), last, null, hasPassword = true),
    )

    @Composable
    private fun Screen(hasPassword: Boolean, state: BackupUiState = BackupUiState(), autoState: AutoBackupUiState? = null) = BackupScreen(
        state = state,
        onEvent = {},
        onRestore = {},
        onBack = {},
        hasPassword = hasPassword,
        last = last.takeIf { hasPassword },
        exampleName = "2026-10-29_0300_forkbook-backup.forkbook",
        passwordSection = { _: SnackbarHostState -> BackupPasswordSection(hasPassword, {}, {}, {}, {}) },
        autoSection = {
            AutoBackupSection(autoState ?: AutoBackupUiState(FolderStatus(null, null, BackupSettings(), null, null, hasPassword)), AutoBackupActions())
        },
    )

    @Test fun backupNoPassword() = capture("${name}_backup") { Screen(hasPassword = false) }

    @Test fun backupWithPassword() = capture("${name}_backup_password_set") { Screen(hasPassword = true, BackupUiState(hasSafetyBackup = true)) }

    @Test fun backupLargeText() {
        if (!phone) return
        capture("${name}_backup_font200", fontScale = 2f) { Screen(hasPassword = true) }
    }

    @Test fun backupAutomatic() = capture("${name}_backup_auto") { Screen(hasPassword = true, autoState = auto) }

    @Test fun backupAutomaticLargeText() {
        if (!phone) return
        capture("${name}_backup_auto_font200", fontScale = 2f) { Screen(hasPassword = true, autoState = auto) }
    }

    @Test fun libraryCards() = capture("${name}_library_notices") {
        LibraryScreen(
            LibraryUiState(LibraryQuery(), emptyList(), loaded = true),
            LibraryActions(),
            remember { SnackbarHostState() },
            notices = {
                val keys = listOf(MissingKey("ai:1", "Gemini 3.5 Flash-Lite"), MissingKey(MissingKeysRepository.USDA, null))
                LibraryNoticeCards(LibraryNotices(keys, BackupNotice.REMINDER, crash = true), NoticeActions())
            },
        )
    }

    private val preview = BackupDialog.Preview(
        BackupPreview(Instant.parse("2026-10-29T03:00:00Z"), "1.0.0", BackupCounts(recipes = 42, shoppingItems = 6, aiServices = 2, reviews = 3), listOf("192.168.1.20:11434")),
        isSafetyBackup = false,
        covers = 30,
        keys = 2,
    )

    @Test fun restorePreview() = capture("${name}_backup_preview") { Screen(hasPassword = true, BackupUiState(dialog = preview)) }

    @Test fun restorePreviewLargeText() {
        if (!phone) return
        capture("${name}_backup_preview_font200", fontScale = 2f) { Screen(hasPassword = true, BackupUiState(dialog = preview)) }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} night={1}")
        fun params(): List<Array<Any>> = ScreensScreenshotTest.params()
    }
}
