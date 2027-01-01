package app.forkbook.ui.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.data.plan.PlanRepository
import app.forkbook.core.domain.plan.Leftovers
import app.forkbook.core.domain.plan.MealPrep
import app.forkbook.core.domain.plan.Stored
import app.forkbook.core.model.MealKind
import app.forkbook.core.model.MealStorage
import app.forkbook.core.model.PlannedCook
import app.forkbook.core.model.PlannedMeal
import app.forkbook.ui.format.Formats
import app.forkbook.ui.help.HelpEntry
import app.forkbook.ui.help.HelpLink
import java.time.LocalDate

// Meal prep on the plan (PLAN-12, PLAN-13): cook once, give the servings days, and where they wait until then.

/** "Cook ahead": how much to make on [date], and the days to eat it. Starts on the next days with that meal still open. */
@Composable
internal fun CookAheadContent(sheet: PlanSheet.Ahead, state: PlanUiState, onAdd: (Double, List<LocalDate>, MealKind) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    var servings by rememberSaveable { mutableDoubleStateOf(sheet.servings.coerceAtLeast(1.0)) }
    var meal by rememberSaveable { mutableStateOf(sheet.meal) }
    // Null until the user taps a day: until then the days follow the servings and the meal.
    var picked by rememberSaveable { mutableStateOf<ArrayList<LocalDate>?>(null) }
    val days = daysAhead(sheet.date)
    val most = MealPrep.daysFor(servings)
    val chosen = (picked ?: MealPrep.suggest(sheet.date, days, most) { state.isOpen(it, meal) }).sorted().take(most)
    SheetColumn(stringResource(R.string.plan_batch), stringResource(R.string.plan_two, sheet.title, dayHeading(sheet.date, state.today))) {
        Stepper(
            stringResource(R.string.plan_to_cook),
            Formats.number(servings, locale),
            canLess = servings - 1 >= maxOf(1, picked?.size ?: 1),
            canMore = servings + 1 <= PlanRepository.MAX_SERVINGS,
            onLess = { servings -= 1 },
            onMore = { servings += 1 },
        )
        PartTitle(stringResource(R.string.plan_ahead_meal))
        MealChips(meal, onPick = { meal = it })
        EatingDays(days, chosen, most, sheet.date, state.today) { picked = ArrayList(it) }
        val left = servings - chosen.size
        if (left >= Leftovers.SMALLEST) Muted(leftText(left))
        PlanButton(stringResource(R.string.plan_add_confirm)) { onAdd(servings, chosen, meal) }
    }
}

/** The days for one serving each, and what they mean for the fridge and the freezer. */
@Composable
internal fun EatingDays(days: List<LocalDate>, chosen: List<LocalDate>, most: Int, cooked: LocalDate, today: LocalDate, onChange: (List<LocalDate>) -> Unit) {
    val full = chosen.size >= most
    PartTitle(stringResource(R.string.plan_ahead_days))
    Muted(stringResource(if (full) R.string.plan_ahead_full else R.string.plan_ahead_days_body))
    DayChips(days, chosen, today, onPick = { onChange(if (it in chosen) chosen - it else chosen + it) }, enabled = { !full || it in chosen })
    val waiting = chosen.groupingBy { MealPrep.automatic(cooked, it) }.eachCount()
    PutAway(Stored((waiting[MealStorage.FRIDGE] ?: 0).toDouble(), (waiting[MealStorage.FREEZER] ?: 0).toDouble()))
}

/** "Fridge: 3 servings · Freezer: 1 serving", with the general guidance behind it. Nothing when nothing waits. */
@Composable
internal fun PutAway(stored: Stored) {
    val fridge = if (stored.fridge > 0) stringResource(R.string.plan_fridge_servings, servingsText(stored.fridge)) else null
    val freezer = if (stored.freezer > 0) stringResource(R.string.plan_freezer_servings, servingsText(stored.freezer)) else null
    val text = if (fridge != null && freezer != null) stringResource(R.string.plan_two, fridge, freezer) else fridge ?: freezer ?: return
    Muted(text)
    StorageGuidance(stringResource(R.string.plan_storage_guidance))
}

@Composable
private fun StorageGuidance(text: String) {
    Muted(text)
    HelpLink(HelpEntry.PLAN_STORAGE)
}

/** "Keep it in": fridge or freezer for one planned serving. The days choose until the user does. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StorageChoice(meal: PlannedMeal, onStorage: (MealStorage) -> Unit) {
    val storage = MealPrep.storage(meal) ?: return
    PartTitle(stringResource(R.string.plan_storage))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MealStorage.entries.forEach { place ->
            FilterChip(
                selected = place == storage,
                onClick = { onStorage(place) },
                label = { Text(stringResource(if (place == MealStorage.FRIDGE) R.string.plan_fridge else R.string.plan_freezer)) },
            )
        }
    }
    when {
        MealPrep.tooLong(meal) -> StorageGuidance(stringResource(R.string.plan_fridge_long))
        storage == MealStorage.FREEZER -> Muted(stringResource(R.string.plan_freezer_thaw))
    }
}

/** Another day for a cook with no meal of its own. What a later day would leave without food is named. */
@Composable
internal fun MoveCookContent(cook: PlannedCook, state: PlanUiState, onMove: (LocalDate) -> Unit) {
    var date by rememberSaveable(cook.id) { mutableStateOf(cook.date) }
    SheetColumn(stringResource(R.string.plan_move_title, cook.title)) {
        DayChips(daysAhead(state.today), listOf(date), state.today, onPick = { date = it })
        TakenOff(state.data.meals.count { it.cook?.id == cook.id && it.date < date })
        PlanButton(stringResource(R.string.plan_move_confirm), enabled = date >= state.today && date != cook.date) { onMove(date) }
    }
}
