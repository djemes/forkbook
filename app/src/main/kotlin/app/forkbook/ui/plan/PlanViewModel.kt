package app.forkbook.ui.plan

import android.content.res.Resources
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.R
import app.forkbook.core.data.Clock
import app.forkbook.core.data.plan.PlanData
import app.forkbook.core.data.plan.PlanRepository
import app.forkbook.core.data.plan.PlanShoppingRepository
import app.forkbook.core.data.plan.PlanUndo
import app.forkbook.core.data.plan.PlanUpkeep
import app.forkbook.core.data.recipe.LibraryRepository
import app.forkbook.core.data.settings.PlanningSettings
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.data.today
import app.forkbook.core.domain.plan.DayBudget
import app.forkbook.core.domain.plan.FIRST_DAY
import app.forkbook.core.domain.plan.Leftover
import app.forkbook.core.domain.plan.Leftovers
import app.forkbook.core.domain.plan.MealPrep
import app.forkbook.core.domain.plan.MealRoom
import app.forkbook.core.domain.plan.PlanDay
import app.forkbook.core.domain.plan.PlanFit
import app.forkbook.core.domain.plan.PlanMath
import app.forkbook.core.domain.plan.PlanWeeks
import app.forkbook.core.domain.taste.RecipeCheck
import app.forkbook.core.model.CookState
import app.forkbook.core.model.LibraryQuery
import app.forkbook.core.model.MealKind
import app.forkbook.core.model.MealStorage
import app.forkbook.core.model.PlanEntryKind
import app.forkbook.core.model.PlanEntryState
import app.forkbook.core.model.PlannedCook
import app.forkbook.core.model.PlannedMeal
import app.forkbook.core.model.RecipeSummary
import app.forkbook.core.model.TasteRule
import app.forkbook.core.model.WeekDays
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale
import javax.inject.Inject

data class PlanUiState(
    val loaded: Boolean = false,
    /** The first-use steps are done or skipped. */
    val setUp: Boolean = true,
    val today: LocalDate = FIRST_DAY,
    /** The first day of the week on screen. */
    val start: LocalDate = FIRST_DAY,
    val days: List<PlanDay> = emptyList(),
    val leftovers: List<Leftover> = emptyList(),
    val budget: DayBudget = DayBudget(),
    val data: PlanData = PlanData(),
    /** The weekdays usually cooked ahead on. */
    val prepDays: WeekDays = WeekDays.NONE,
    /** Recipes against the diet style and "Never use" foods, by ID. */
    val checks: Map<String, RecipeCheck> = emptyMap(),
    /** Something Forkbook noticed and asks about (PLAN-19). */
    val question: TasteRule? = null,
) {
    val end: LocalDate get() = start.plusDays(PlanMath.DAYS_IN_WEEK - 1)
    val isThisWeek: Boolean get() = today in start..end

    /** Days that have passed fold away in the week that's under way, so today comes first. */
    val earlier: List<PlanDay> get() = if (isThisWeek) days.filter { it.date < today } else emptyList()
    val shown: List<PlanDay> get() = days - earlier.toSet()

    /** Something on this week besides fixed meals. */
    val anyPlanned: Boolean get() = days.any { day -> day.batches.isNotEmpty() || day.meals.any { it.kind != PlanEntryKind.FIXED } }
    /** A meal from today on waits for something: Fill my week has work. */
    val canFill: Boolean get() = days.any { it.date >= today && it.open.isNotEmpty() }
    val canClear: Boolean get() = end >= today && anyPlanned

    /** Last week has something to copy, and this one still has days for it. */
    val canCopy: Boolean
        get() = end >= today && data.meals.any { it.kind != PlanEntryKind.FIXED && it.date < start && it.date >= start.minusDays(PlanMath.DAYS_IN_WEEK) }

    fun day(date: LocalDate): PlanDay? = days.firstOrNull { it.date == date }

    /** A meal or batch by its ID: a fixed meal that isn't stored is on its day only. */
    fun meal(id: String): PlannedMeal? = days.flatMap { it.meals }.firstOrNull { it.id == id } ?: data.meals.firstOrNull { it.id == id }

    fun cook(id: String): PlannedCook? = data.cooks.firstOrNull { it.id == id }

    fun left(cook: PlannedCook): Double = Leftovers.of(cook, data.meals)

    /** A prep day with nothing to cook ahead on it yet. */
    fun prepOpen(day: PlanDay): Boolean =
        day.date.dayOfWeek in prepDays && day.batches.isEmpty() && MealPrep.toPrepare(day.date, data.cooks, data.meals).isEmpty()

    /** [meal] is planned on [date]'s setting and still empty, in this week or a later one. */
    fun isOpen(date: LocalDate, meal: MealKind): Boolean = meal in data.days(date, 1, today).single().open

    /** The room for a meal with nothing planned yet, or only [without], which is being swapped; none for a second one beside it, which would only get the crumbs. */
    fun room(date: LocalDate, meal: MealKind, without: String? = null): MealRoom {
        val taken = { day: PlanDay -> day.meals.any { it.id != without && it.meal == meal && it.state == PlanEntryState.PLANNED } }
        val day = day(date)?.takeIf { !taken(it) } ?: return MealRoom(null, null)
        return PlanMath.room(budget, data.slots, day.meals, day.open, meal, without).rounded()
    }
}

/** A cook the shopping sheet can add. */
data class ShopChoice(
    val cook: PlannedCook,
    /** This cook is on the list already, so it can't be added twice. */
    val onList: Boolean,
    /** It starts ticked: not on the list, its recipe neither, and not left out before. */
    val ticked: Boolean,
    /** Its recipe is on the list from elsewhere, which is why it isn't ticked. */
    val recipeOnList: Boolean = false,
)

/** What a plan says after a change, with its Undo: of the plan, or [takeBack] for anything else. */
class PlanEvent(val undo: PlanUndo? = null, val takeBack: (() -> Unit)? = null, val message: (Resources, Locale) -> String)

/** The plan page (PLAN-3): a week at a time, and everything done to it. Every change has an Undo. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
@Suppress("TooManyFunctions") // One function per thing the page does.
class PlanViewModel @Inject constructor(
    private val plan: PlanRepository,
    private val upkeep: PlanUpkeep,
    private val shopping: PlanShoppingRepository,
    private val settings: SettingsRepository,
    library: LibraryRepository,
    private val clock: Clock,
    private val savedState: SavedStateHandle,
) : ViewModel() {
    private val locale get() = Locale.getDefault()
    private val today = MutableStateFlow(clock.today())

    /** The week on screen; null follows today. */
    private val week = savedState.getStateFlow<String?>(KEY_WEEK, null)

    private val events = Channel<PlanEvent>(Channel.BUFFERED)
    val event: Flow<PlanEvent> = events.receiveAsFlow()

    val state: StateFlow<PlanUiState> = combine(today, week) { now, shown -> now to (shown?.let(LocalDate::parse) ?: PlanWeeks.start(now, locale)) }
        .flatMapLatest { (now, start) ->
            // The week before too: for Copy last week, and for what was cooked then and is still left.
            combine(plan.observe(start.minusDays(Leftovers.LOOK_BACK_DAYS)), settings.settings) { data, set ->
                build(data, now, start, set.planning)
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), PlanUiState())

    private fun build(data: PlanData, now: LocalDate, start: LocalDate, planning: PlanningSettings): PlanUiState {
        val end = start.plusDays(PlanMath.DAYS_IN_WEEK - 1)
        val from = start.minusDays(Leftovers.LOOK_BACK_DAYS)
        return PlanUiState(
            loaded = true,
            setUp = planning.setUp,
            today = now,
            start = start,
            days = data.days(start, PlanMath.DAYS_IN_WEEK.toInt(), now),
            leftovers = Leftovers.list(data.cooks.filter { it.date in from..end }, data.meals),
            budget = DayBudget(planning.budgetKcal, planning.proteinG),
            data = data,
            prepDays = WeekDays(planning.prepDays),
        )
    }

    /** The day may have changed while the app was away. */
    fun refresh() {
        today.value = clock.today()
        viewModelScope.launch { upkeep.settle() }
    }

    fun previousWeek() = showWeek(state.value.start.minusDays(PlanMath.DAYS_IN_WEEK))

    fun nextWeek() = showWeek(state.value.start.plusDays(PlanMath.DAYS_IN_WEEK))

    private fun showWeek(start: LocalDate) {
        if (!state.value.loaded) return
        savedState[KEY_WEEK] = start.toString().takeIf { start != PlanWeeks.start(today.value, locale) }
    }

    // ---- The recipe picker

    private val search = MutableStateFlow("")
    val searchText: StateFlow<String> = search.asStateFlow()

    /** The Library, or what the search finds in it. */
    val recipes: StateFlow<List<RecipeSummary>?> = search.flatMapLatest { library.observeLibrary(LibraryQuery(text = it)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    fun setSearch(text: String) {
        search.value = text
    }

    // ---- Changes

    /** Cooked at the servings its page opens with; the rest of them are left over, which the message says. */
    fun addRecipe(recipe: RecipeSummary, date: LocalDate, meal: MealKind) = viewModelScope.launch {
        val undo = plan.addRecipe(recipe.id, date, meal) ?: return@launch
        val data = plan.read(date)
        val left = data.cooks.filter { it.recipeId == recipe.id }.maxByOrNull { cook -> data.meals.filter { it.cook?.id == cook.id }.maxOfOrNull { it.position } ?: 0 }
            ?.let { Leftovers.of(it, data.meals) } ?: 0.0
        events.send(
            PlanEvent(undo) { res, loc ->
                if (left < Leftovers.SMALLEST) {
                    res.getString(R.string.plan_added, recipe.title)
                } else {
                    res.getString(R.string.plan_added_left, recipe.title, servingsText(res, left, loc))
                }
            },
        )
    }

    fun addLeftover(cook: PlannedCook, date: LocalDate, meal: MealKind) =
        change({ plan.addLeftover(cook.id, date, meal) }) { res, _ -> res.getString(R.string.plan_added, cook.title) }

    /** One serving on each of [days]. */
    fun addLeftovers(cook: PlannedCook, days: List<LocalDate>, meal: MealKind) = change({
        // Under one whole serving is left: what there is, on one day.
        if (state.value.left(cook) < 1) plan.addLeftover(cook.id, days.first(), meal) else plan.addLeftovers(cook.id, days, meal)
    }) { res, _ -> addedText(res, cook.title, days.size) }

    /** Cooked on the sheet's day, eaten on [days]. */
    internal fun cookAhead(sheet: PlanSheet.Ahead, servings: Double, days: List<LocalDate>, meal: MealKind) =
        change({ plan.addAhead(sheet.recipeId, sheet.date, servings, days, meal) }) { res, _ -> addedText(res, sheet.title, days.size) }

    private fun addedText(res: Resources, title: String, days: Int): String =
        if (days < 2) res.getString(R.string.plan_added, title) else res.getQuantityString(R.plurals.plan_added_days, days, title, days)

    fun setCooked(cook: PlannedCook, servings: Double) = viewModelScope.launch { plan.setCooked(cook.id, servings) }

    fun moveCook(cook: PlannedCook, date: LocalDate) =
        change({ plan.moveCook(cook.id, date) }) { res, _ -> res.getString(R.string.plan_moved, cook.title) }

    fun setStorage(meal: PlannedMeal, storage: MealStorage) = viewModelScope.launch { plan.setStorage(meal.id, storage) }

    fun addOut(date: LocalDate, meal: MealKind, title: String, kcal: Double?) =
        change({ plan.addOut(date, meal, title, kcal) }) { res, _ -> res.getString(R.string.plan_added, title) }

    fun changeOut(id: String, title: String, kcal: Double?) = viewModelScope.launch { plan.changeOut(id, title, kcal) }

    /** Straight from the steppers, with nothing to say. */
    fun setServings(id: String, cooked: Double, mine: Double) = viewModelScope.launch { plan.setServings(id, cooked, mine) }

    fun move(meal: PlannedMeal, date: LocalDate, to: MealKind) =
        change({ plan.move(meal.id, date, to) }) { res, _ -> res.getString(R.string.plan_moved, meal.title) }

    fun remove(meal: PlannedMeal, withRest: Boolean) = change({
        // A fixed meal isn't stored until its day is changed.
        if (meal.kind == PlanEntryKind.FIXED) plan.setFixedOff(meal, true) else plan.remove(meal.id, withRest)
    }) { res, _ -> res.getString(if (meal.kind == PlanEntryKind.FIXED) R.string.plan_fixed_off else R.string.plan_removed, meal.title) }

    fun setSkipped(meal: PlannedMeal, skipped: Boolean) = change({
        if (meal.kind == PlanEntryKind.FIXED) plan.setFixedOff(meal, skipped) else plan.setSkipped(meal.id, skipped)
    }) { res, _ ->
        val off = if (meal.kind == PlanEntryKind.FIXED) R.string.plan_fixed_off else R.string.plan_skipped_done
        res.getString(if (skipped) off else R.string.plan_back_on, meal.title)
    }

    fun removeCook(cook: PlannedCook) = change({ plan.removeCook(cook.id) }) { res, _ -> res.getString(R.string.plan_removed, cook.title) }

    fun markCooked(cook: PlannedCook) = change({ plan.markCooked(cook.id) }) { res, _ -> res.getString(R.string.plan_cooked_done, cook.title) }

    /** What's left was shared or thrown away. */
    fun markGone(cook: PlannedCook) = change({ plan.markGone(cook.id, state.value.left(cook)) }) { res, _ -> res.getString(R.string.plan_gone_done, cook.title) }

    fun copyLastWeek() = viewModelScope.launch {
        val undo = plan.copyLastWeek(state.value.start)
        events.send(PlanEvent(undo) { res, _ -> res.getString(if (undo == null) R.string.plan_copy_nothing else R.string.plan_copied) })
    }

    fun clearWeek() = change({ plan.clearWeek(state.value.start) }) { res, _ -> res.getString(R.string.plan_cleared) }

    fun undo(undo: PlanUndo) = viewModelScope.launch { plan.undo(undo) }

    private fun change(edit: suspend () -> PlanUndo?, message: (Resources, Locale) -> String) = viewModelScope.launch {
        val undo = edit() ?: return@launch
        events.send(PlanEvent(undo, message = message))
    }

    // ---- The shopping list

    private val shop = MutableStateFlow<List<ShopChoice>?>(null)

    /** The week's cooks still ahead, while the shopping sheet is open. */
    val shopChoices: StateFlow<List<ShopChoice>?> = shop.asStateFlow()

    fun openShopping() = viewModelScope.launch {
        val s = state.value
        val ahead = s.data.cooks.filter { it.date in maxOf(s.start, s.today)..s.end && it.state == CookState.PLANNED && it.recipe != null }
        val cooksOnList = shopping.onList.first().map { it.cookId }.toSet()
        val recipesOnList = shopping.alreadyOnList(ahead.mapNotNull { it.recipeId })
        shop.value = ahead.map { cook ->
            val onList = cook.id in cooksOnList
            val recipeOnList = cook.recipeId in recipesOnList
            ShopChoice(cook, onList, ticked = !onList && !recipeOnList && cook.id !in s.data.shopped, recipeOnList = recipeOnList)
        }
    }

    fun closeShopping() {
        shop.value = null
    }

    fun addToShopping(cooks: List<PlannedCook>) = viewModelScope.launch {
        closeShopping()
        val added = shopping.add(cooks, settings.settings.first().pantry.hidden)
        if (added > 0) events.send(PlanEvent { res, _ -> res.getString(R.string.shopping_added) })
    }

    private companion object {
        const val KEY_WEEK = "week"
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
