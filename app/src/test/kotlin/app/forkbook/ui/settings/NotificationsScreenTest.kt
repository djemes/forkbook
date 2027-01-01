package app.forkbook.ui.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.notify.Channel
import app.forkbook.core.data.settings.NotificationSettings
import app.forkbook.ui.theme.ForkbookTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Settings › Notifications, Forkcast's page (SET-9). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class NotificationsScreenTest {
    @get:Rule val compose = createComposeRule()

    private var channel: Channel? = null
    private var countdown: Boolean? = null
    private var imports: Boolean? = null
    private var backupFailed: Boolean? = null
    private var reminder: Boolean? = null
    private var system = 0
    private var prep: Boolean? = null
    private var freezer: Boolean? = null
    private var freezerTime: Int? = null

    private fun page(settings: NotificationSettings = NotificationSettings(), allowed: Boolean = true) = compose.setContent {
        ForkbookTheme {
            NotificationsScreen(
                settings = settings,
                allowed = allowed,
                onOpenSystem = { system++ },
                onChannel = { channel = it },
                onTimerCountdown = { countdown = it },
                onImports = { imports = it },
                onBack = {},
                onBackupFailed = { backupFailed = it },
                backupReminder = true,
                onBackupReminder = { reminder = it },
                plan = PlanReminderActions(onPrep = { prep = it }, onFreezer = { freezer = it }, onFreezerTime = { freezerTime = it }),
            )
        }
    }

    @Test fun theLineShowsOnlyOnceAndroidHasBeenAsked() {
        page(NotificationSettings(permissionAsked = false), allowed = false)
        compose.onNodeWithText("Notifications are off for Forkbook in Android settings.").assertDoesNotExist()
    }

    @Test fun whenTheyreOffTheLineOpensAndroidsSettings() {
        page(NotificationSettings(permissionAsked = true), allowed = false)
        compose.onNodeWithText("Notifications are off for Forkbook in Android settings.").assertIsDisplayed()
        compose.onNodeWithText("Open Android settings").performClick()
        assertThat(system).isEqualTo(1)
    }

    @Test fun timerAlarmsHasNoSwitchAndOpensItsChannel() {
        page()
        compose.onNodeWithText("Timer alarms").performClick()
        assertThat(channel).isEqualTo(Channel.TIMER_ALARMS)
    }

    @Test fun theSwitchesShowAndChange() {
        page(NotificationSettings(timerCountdownEnabled = true, importsEnabled = false))
        compose.onNodeWithText("Timer countdown").assertIsOn()
        compose.onNodeWithText("Imports").assertIsOff()
        compose.onNodeWithText("Timer countdown").performClick()
        compose.onNodeWithText("Imports").performClick()
        assertThat(countdown).isFalse()
        assertThat(imports).isTrue()
    }

    @Test fun thereAreNoQuietHours() {
        page()
        compose.onNodeWithText("Quiet hours").assertDoesNotExist()
    }

    /** Off until turned on; the time shows only then, and the clock changes it. */
    @Test fun theMealPlansRemindersHaveATime() {
        page(NotificationSettings(freezerEnabled = true))
        compose.onNodeWithContentDescription("Change time for Cooking ahead").assertDoesNotExist()
        compose.onNodeWithText("Cooking ahead").performScrollTo().assertIsOff().performClick()
        assertThat(prep).isTrue()
        compose.onNodeWithText("8:00", substring = true).assertExists()
        compose.onNodeWithContentDescription("Change time for Out of the freezer").performScrollTo().performClick()
        compose.onNodeWithText("OK").performClick()
        assertThat(freezerTime).isEqualTo(20 * 60)
        assertThat(freezer).isNull()
    }

    @Test fun backupProblemsAndTheReminderSitWithTheOthers() {
        page(NotificationSettings(backupFailedEnabled = true))
        compose.onNodeWithText("Backup problems").performScrollTo().assertIsOn().performClick()
        compose.onNodeWithText("Remind me to back up").performScrollTo().assertIsOn().performClick()
        assertThat(backupFailed).isFalse()
        assertThat(reminder).isFalse()
    }
}
