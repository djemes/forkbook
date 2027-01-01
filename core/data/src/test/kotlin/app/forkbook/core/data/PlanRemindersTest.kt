package app.forkbook.core.data

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.Looper
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.WorkManagerTestInitHelper
import app.forkbook.core.data.notify.Channel
import app.forkbook.core.data.notify.Notifier
import app.forkbook.core.data.notify.PlanReminders
import app.forkbook.core.data.notify.ReminderScheduler
import app.forkbook.core.data.notify.ReminderWorker
import app.forkbook.core.data.settings.DevicePrefs
import app.forkbook.core.data.settings.DeviceState
import app.forkbook.core.data.settings.NotificationSettings
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.MealKind.DINNER
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.Step
import app.forkbook.core.model.WeekDays
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/** The plan's reminders (PLAN-14): what they say, once a day, and the job that runs them. */
@RunWith(AndroidJUnit4::class)
class PlanRemindersTest {
    private val t = TestDb()
    private val device = DevicePrefs(t.context).also { d -> d.update { DeviceState() } }
    private val reminders = PlanReminders(t.context, Notifier(t.context), t.settings, t.plan, device) { t.now }
    private val scheduler = ReminderScheduler(t.context, t.settings, reminders)
    private val nm = t.context.getSystemService(NotificationManager::class.java)

    @Before fun setUp() {
        Channel.createAll(t.context)
        shadowOf(t.context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        at(SUNDAY, 10, 5)
    }

    @After fun close() = t.close()

    private fun at(day: LocalDate, hour: Int, minute: Int) {
        t.now = day.atTime(hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    private suspend fun turnOn(change: (NotificationSettings) -> NotificationSettings) = t.settings.update { it.copy(notifications = change(it.notifications)) }

    private suspend fun add(id: String, title: String) =
        t.repository.save(Recipe(id, title, servings = 6.0, ingredients = listOf(Ingredient("$id-i", "200 g flour")), steps = listOf(Step("$id-s", "Cook."))))

    private fun text(tag: String): String? = shadowOf(nm).getNotification(tag, 1)?.extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()

    @Test fun nothingIsSaidUntilItsTurnedOnOrWhenNothingIsPlanned() = runTest {
        add("a", "Chili")
        t.plan.addAhead("a", SUNDAY, 4.0, emptyList(), DINNER)
        reminders.run()
        assertThat(text("plan_prep")).isNull()
        turnOn { it.copy(prepEnabled = true) }
        t.plan.clearWeek(SUNDAY)
        reminders.run()
        assertThat(text("plan_prep")).isNull()
    }

    @Test fun whatToCookAheadIsNamedOnceADay() = runTest {
        add("a", "Chili")
        add("b", "Curry")
        turnOn { it.copy(prepEnabled = true) }
        t.plan.addAhead("a", SUNDAY, 4.0, listOf(SUNDAY.plusDays(1)), DINNER)
        at(SUNDAY, 10, 6)
        t.plan.addAhead("b", SUNDAY, 4.0, emptyList(), DINNER)
        reminders.run()
        assertThat(text("plan_prep")).isEqualTo("To make today: Chili and Curry.")
        nm.cancelAll()
        reminders.run()
        assertThat(text("plan_prep")).isNull()
        // Too late for its time, it waits for tomorrow instead of coming hours late.
        device.update { DeviceState() }
        at(SUNDAY, 12, 0)
        reminders.run()
        assertThat(text("plan_prep")).isNull()
    }

    @Test fun aPrepDayWithNothingPlannedSaysSoUntilSomethingIsCooked() = runTest {
        add("a", "Chili")
        turnOn { it.copy(prepEnabled = true) }
        t.settings.update { it.copy(planning = it.planning.copy(prepDays = WeekDays.NONE.with(DayOfWeek.SUNDAY, true).bits)) }
        reminders.run()
        assertThat(text("plan_prep")).contains("nothing is planned to cook ahead yet")
        nm.cancelAll()
        device.update { DeviceState() }
        t.plan.addAhead("a", SUNDAY, 4.0, emptyList(), DINNER)
        t.plan.markCooked(t.plan.read(SUNDAY).cooks.single().id)
        reminders.run()
        assertThat(text("plan_prep")).isNull()
    }

    @Test fun theEveningBeforeNamesWhatComesOutOfTheFreezer() = runTest {
        add("a", "Chili")
        turnOn { it.copy(freezerEnabled = true) }
        t.plan.addAhead("a", SUNDAY, 4.0, listOf(SUNDAY.plusDays(2), SUNDAY.plusDays(5)), DINNER)
        at(SUNDAY.plusDays(1), 20, 1)
        reminders.run()
        assertThat(text("plan_freezer")).isNull()
        at(SUNDAY.plusDays(4), 20, 1)
        reminders.run()
        assertThat(text("plan_freezer")).isEqualTo("For tomorrow: Chili. Let it thaw in the fridge.")
    }

    /** The job plans its own next run without cancelling itself, and turning everything off ends it. */
    @Test fun theJobFollowsItself() = runTest {
        val factory = object : WorkerFactory() {
            override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker =
                ReminderWorker(appContext, workerParameters, reminders, scheduler)
        }
        WorkManagerTestInitHelper.initializeTestWorkManager(
            t.context,
            Configuration.Builder().setMinimumLoggingLevel(Log.ERROR).setWorkerFactory(factory).build(),
            WorkManagerTestInitHelper.ExecutorsMode.PRESERVE_EXECUTORS,
        )
        val work = WorkManager.getInstance(t.context)
        suspend fun jobs() = work.getWorkInfosForUniqueWork(ReminderScheduler.NAME).get()
        add("a", "Chili")
        t.plan.addAhead("a", SUNDAY, 4.0, emptyList(), DINNER)
        turnOn { it.copy(prepEnabled = true) }
        at(SUNDAY, 9, 0)
        scheduler.schedule(ExistingWorkPolicy.KEEP)
        val first = jobs().single()
        assertThat(first.initialDelayMillis).isEqualTo(TimeUnit.MINUTES.toMillis(61))
        // The app starting again keeps the job it has.
        scheduler.schedule(ExistingWorkPolicy.KEEP)
        assertThat(jobs().single().id).isEqualTo(first.id)

        at(SUNDAY, 10, 1)
        WorkManagerTestInitHelper.getTestDriver(t.context)!!.setInitialDelayMet(first.id)
        val end = System.currentTimeMillis() + 10_000
        while (jobs().none { it.id == first.id && it.state == WorkInfo.State.SUCCEEDED } && System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        assertThat(text("plan_prep")).isEqualTo("To make today: Chili.")
        val after = jobs()
        assertThat(after.first { it.id == first.id }.state).isEqualTo(WorkInfo.State.SUCCEEDED)
        val next = after.single { it.id != first.id }
        assertThat(next.state).isEqualTo(WorkInfo.State.ENQUEUED)
        assertThat(next.initialDelayMillis).isEqualTo(TimeUnit.MINUTES.toMillis(24 * 60))

        turnOn { it.copy(prepEnabled = false) }
        scheduler.schedule(ExistingWorkPolicy.REPLACE)
        assertThat(jobs().none { it.state == WorkInfo.State.ENQUEUED }).isTrue()
    }

    private companion object {
        val SUNDAY: LocalDate = LocalDate.parse("2027-01-03")
    }
}
