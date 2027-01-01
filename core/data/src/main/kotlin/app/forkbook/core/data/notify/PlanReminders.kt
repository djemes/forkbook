package app.forkbook.core.data.notify

import android.content.Context
import android.icu.text.ListFormatter
import app.forkbook.core.data.Clock
import app.forkbook.core.data.R
import app.forkbook.core.data.plan.PlanRepository
import app.forkbook.core.data.settings.DevicePrefs
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.data.today
import app.forkbook.core.domain.plan.Leftovers
import app.forkbook.core.domain.plan.MealPrep
import app.forkbook.core.domain.plan.ReminderRules
import app.forkbook.core.model.WeekDays
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The meal plan's reminders (SET-9, PLAN-14), run by [ReminderWorker] as Forkcast's `NotificationEngine` is. Each comes at
 * most once a day, only when there's something to say, and opens the plan.
 */
@Singleton
class PlanReminders @Inject constructor(
    @ApplicationContext private val context: Context,
    private val notifier: Notifier,
    private val settings: SettingsRepository,
    private val plan: PlanRepository,
    private val device: DevicePrefs,
    private val clock: Clock,
) {
    private enum class Kind(val tag: String) { PREP("plan_prep"), FREEZER("plan_freezer") }

    /** Minutes after midnight, on the phone's clock. */
    fun now(): Int = Instant.ofEpochMilli(clock.now()).atZone(ZoneId.systemDefault()).let { it.hour * MINUTES_PER_HOUR + it.minute }

    /** The times of the reminders that are on. */
    suspend fun minutes(): List<Int> = reminders().map { it.second }

    /** Posts what's due now and hasn't had its turn today. */
    suspend fun run() {
        val now = now()
        val today = clock.today()
        reminders().filter { (_, minute) -> ReminderRules.isDue(now, minute) }.forEach { (kind, _) ->
            if (!takeTurn(kind, today)) return@forEach
            when (kind) {
                Kind.PREP -> prep(today)
                Kind.FREEZER -> freezer(today)
            }
        }
    }

    private suspend fun reminders(): List<Pair<Kind, Int>> {
        val s = settings.settings.first().notifications
        return listOfNotNull((Kind.PREP to s.prepMinute).takeIf { s.prepEnabled }, (Kind.FREEZER to s.freezerMinute).takeIf { s.freezerEnabled })
    }

    /** False when [kind] had its turn today. Yesterday's are forgotten. */
    private fun takeTurn(kind: Kind, today: LocalDate): Boolean {
        val turn = "${kind.name.lowercase()}:$today"
        if (turn in device.state.value.remindersFired) return false
        device.update { d -> d.copy(remindersFired = d.remindersFired.filter { it.endsWith(":$today") }.toSet() + turn) }
        return true
    }

    /** What there is to cook ahead today; on a prep day with nothing planned, that it's the day for it. */
    private suspend fun prep(today: LocalDate) {
        val data = plan.read(today)
        val cooks = MealPrep.toPrepare(today, data.cooks, data.meals)
        val prepDay = today.dayOfWeek in WeekDays(settings.settings.first().planning.prepDays)
        // Cooked already, nothing is left to remind about.
        val started = data.cooks.any { it.date == today && it !in cooks && Leftovers.of(it, data.meals.filter { m -> m.date == today }) >= Leftovers.SMALLEST }
        val text = when {
            cooks.isNotEmpty() -> context.getString(R.string.notif_prep, names(cooks.map { it.title }))
            prepDay && !started -> context.getString(R.string.notif_prep_open)
            else -> return
        }
        post(Kind.PREP, R.string.notif_prep_title, text)
    }

    private suspend fun freezer(today: LocalDate) {
        val tomorrow = today.plusDays(1)
        val meals = MealPrep.fromFreezer(tomorrow, plan.read(tomorrow).meals)
        if (meals.isNotEmpty()) post(Kind.FREEZER, R.string.notif_freezer_title, context.getString(R.string.notif_freezer, names(meals.map { it.title })))
    }

    private fun names(titles: List<String>): String =
        ListFormatter.getInstance(context.resources.configuration.locales[0]).format(titles.distinct())

    private fun post(kind: Kind, title: Int, text: String) = notifier.post(Channel.PLANNING, kind.tag, context.getString(title), text, OpenExtra.PLAN)

    private companion object {
        const val MINUTES_PER_HOUR = 60
    }
}
