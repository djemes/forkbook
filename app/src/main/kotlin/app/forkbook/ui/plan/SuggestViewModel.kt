package app.forkbook.ui.plan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.R
import app.forkbook.core.data.plan.PlanRepository
import app.forkbook.core.data.plan.PlanSuggester
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.data.taste.TasteRepository
import app.forkbook.core.domain.plan.RankedRecipe
import app.forkbook.core.domain.plan.SwapWhy
import app.forkbook.core.domain.plan.WeekFill
import app.forkbook.core.domain.taste.RecipeCheck
import app.forkbook.core.model.PlannedMeal
import app.forkbook.core.model.RecipeSummary
import app.forkbook.core.model.SwapReason
import app.forkbook.core.model.TasteRule
import app.forkbook.core.model.TasteState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

/** "Fill my week" while its sheet is open. */
data class FillUi(
    /** "Cook once, eat twice". */
    val twice: Boolean = true,
    /** The week as suggested; null while it's worked out. */
    val week: WeekFill? = null,
    /** The daily budget is too low for Forkbook to choose meals by itself (PLAN-2). */
    val off: Boolean = false,
)

/** A swap while its sheet is open. */
data class SwapUi(
    val mealId: String,
    val why: SwapWhy = SwapWhy(),
    /** What the recipe is made of, to say which one isn't liked. */
    val ingredients: List<String> = emptyList(),
    /** Best first; null while they're worked out. */
    val options: List<RankedRecipe>? = null,
)

/** What Forkbook suggests for the plan, and what it asks (PLAN-15 to PLAN-19): on the phone, and only when asked. */
@HiltViewModel
@Suppress("TooManyFunctions") // One function for each thing the three sheets do.
class SuggestViewModel @Inject constructor(
    private val suggester: PlanSuggester,
    private val taste: TasteRepository,
    private val plan: PlanRepository,
    private val settings: SettingsRepository,
) : ViewModel() {
    private val events = Channel<PlanEvent>(Channel.BUFFERED)
    val event: Flow<PlanEvent> = events.receiveAsFlow()

    /** Recipes against the user's diet style and "Never use" foods, by ID. */
    val checks: StateFlow<Map<String, RecipeCheck>> = suggester.checks.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyMap())

    /** One question at a time. */
    val question: StateFlow<TasteRule?> = taste.rules.map { rules -> rules.firstOrNull { it.state == TasteState.SUGGESTED } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    fun answer(rule: TasteRule, yes: Boolean) = viewModelScope.launch {
        taste.answer(rule, yes)
        events.send(PlanEvent(takeBack = { viewModelScope.launch { taste.ask(rule) } }) { res, _ -> res.getString(if (yes) R.string.taste_yes_done else R.string.taste_no_done) })
    }

    // ---- Fill my week

    private val filling = MutableStateFlow<FillUi?>(null)
    val fill: StateFlow<FillUi?> = filling.asStateFlow()
    private var job: Job? = null

    /** Recipes turned down while the sheet is open. */
    private var avoid = emptySet<String>()

    /** Once each time the sheet opens: turning the phone keeps what's there. */
    fun openFill(start: LocalDate) {
        if (filling.value != null) return
        avoid = emptySet()
        work { suggest(start, settings.settings.first().planning.cookTwice) }
    }

    fun closeFill() {
        job?.cancel()
        filling.value = null
    }

    fun setTwice(start: LocalDate, twice: Boolean) = work {
        settings.update { it.copy(planning = it.planning.copy(cookTwice = twice)) }
        suggest(start, twice)
    }

    /** Another week, without what was suggested so far; once the Library has nothing else, it starts over. */
    fun suggestAgain(start: LocalDate) {
        val now = filling.value ?: return
        val week = now.week ?: return
        work {
            avoid = avoid + week.recipeIds
            suggest(start, now.twice)
            val recipes = filling.value?.week?.recipeIds.orEmpty()
            if (avoid.containsAll(recipes)) avoid = recipes
        }
    }

    /** Another recipe for one suggested meal; the others stay. */
    fun another(start: LocalDate, meal: PlannedMeal) {
        val now = filling.value ?: return
        val week = now.week ?: return
        work {
            avoid = avoid + setOfNotNull(meal.cook?.recipeId)
            filling.value = now.copy(week = suggester.another(start, now.twice, week, meal, avoid) ?: week)
        }
    }

    fun use(week: WeekFill) = viewModelScope.launch {
        val undo = plan.use(week) ?: return@launch
        events.send(PlanEvent(undo) { res, _ -> res.getString(R.string.plan_filled) })
    }

    private suspend fun suggest(start: LocalDate, twice: Boolean) {
        val week = suggester.fill(start, twice, avoid)
        filling.value = FillUi(twice, week, off = week == null)
    }

    // ---- Swap

    private val swapping = MutableStateFlow<SwapUi?>(null)
    val swap: StateFlow<SwapUi?> = swapping.asStateFlow()

    fun openSwap(meal: PlannedMeal) {
        if (swapping.value?.mealId == meal.id) return
        swapping.value = SwapUi(meal.id)
        // By itself: a reason tapped meanwhile works the list out again, and must not stop this.
        viewModelScope.launch {
            val ingredients = meal.cook?.recipeId?.let { suggester.ingredients(it) }.orEmpty()
            swapping.update { if (it?.mealId == meal.id) it.copy(ingredients = ingredients) else it }
        }
        work { options(meal, SwapWhy()) }
    }

    private suspend fun options(meal: PlannedMeal, why: SwapWhy) {
        val options = suggester.swaps(meal, why)
        swapping.update { if (it?.mealId == meal.id) it.copy(options = options) else it }
    }

    fun closeSwap() {
        job?.cancel()
        swapping.value = null
    }

    /** The reason changes the list's order at once; tapping it again takes it back. */
    fun setReason(meal: PlannedMeal, reason: SwapReason) = setWhy(meal) { if (this.reason == reason) SwapWhy() else SwapWhy(reason) }

    fun setDisliked(meal: PlannedMeal, food: String) = setWhy(meal) { copy(food = food.takeIf { it != this.food }) }

    private fun setWhy(meal: PlannedMeal, change: SwapWhy.() -> SwapWhy) {
        val why = swapping.value?.takeIf { it.mealId == meal.id }?.why?.change() ?: return
        swapping.update { it?.copy(why = why) }
        work { options(meal, why) }
    }

    fun swap(meal: PlannedMeal, recipe: RecipeSummary, servings: Double = 1.0) = viewModelScope.launch {
        val why = swapping.value?.takeIf { it.mealId == meal.id }?.why ?: SwapWhy()
        closeSwap()
        val undo = plan.swap(meal.id, recipe.id, servings, why) ?: return@launch
        events.send(PlanEvent(undo) { res, _ -> res.getString(R.string.plan_swapped, recipe.title) })
    }

    /** One piece of work at a time: a newer tap replaces an older one. */
    private fun work(block: suspend () -> Unit) {
        job?.cancel()
        job = viewModelScope.launch { block() }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
