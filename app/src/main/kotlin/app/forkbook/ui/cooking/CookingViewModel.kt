package app.forkbook.ui.cooking

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.core.data.recipe.CookingRecord
import app.forkbook.core.data.recipe.RecipeRepository
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.data.timer.TimerAlarms
import app.forkbook.core.data.timer.TimerEngine
import app.forkbook.core.domain.cooking.CookingLine
import app.forkbook.core.domain.cooking.CookingLines
import app.forkbook.core.domain.cooking.StepIngredients
import app.forkbook.core.domain.cooking.StepPart
import app.forkbook.core.domain.cooking.StepParts
import app.forkbook.core.domain.units.Scaler
import app.forkbook.core.domain.units.ServingScale
import app.forkbook.core.model.KitchenTimer
import app.forkbook.core.model.Rating
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.UnitSystem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One step as cooking mode shows it. Everything here is worked out from the recipe, never stored. */
data class CookStep(
    val index: Int,
    val section: String?,
    val parts: List<StepPart>,
    /** Ingredients the step mentions (CK-3), by id. */
    val ingredientIds: List<String>,
    /** The source's timer for a step whose words name no time (recipe format 2, `timer_minutes`): one more chip. */
    val sourceTimerMs: Long? = null,
) {
    val durations: List<StepPart.Duration> get() = parts.filterIsInstance<StepPart.Duration>()
}

/** A timer the recipe will call for, for "You'll need" (CK-2). */
data class NeededTimer(val durationMs: Long, val name: String?)

/** A timer about to start. */
data class TimerRequest(val label: String, val stepIndex: Int, val durationMs: Long)

/** What the recipe says at the chosen servings and units. */
data class CookingContent(
    val lines: Map<String, CookingLine> = emptyMap(),
    val steps: List<CookStep> = emptyList(),
    val needed: List<NeededTimer> = emptyList(),
)

data class CookingUiState(
    val loaded: Boolean = false,
    val recipe: Recipe? = null,
    val content: CookingContent = CookingContent(),
    /** 0 is "Before you start", then one page per step, then the finish. */
    val page: Int = 0,
    val servings: Double = 1.0,
    val units: UnitSystem = UnitSystem.METRIC,
    /** The Settings default, so the chip can show when [units] is temporary (CK-8). */
    val defaultUnits: UnitSystem = UnitSystem.METRIC,
    val checked: Set<String> = emptySet(),
    val timers: List<KitchenTimer> = emptyList(),
    val keepScreenOn: Boolean = true,
    val useClockApp: Boolean = false,
    val notificationsAsked: Boolean = false,
    val finished: Boolean = false,
) {
    val stepCount: Int get() = content.steps.size
    val lastPage: Int get() = stepCount + 1
    val scaled: Boolean get() = recipe != null && servings != recipe.servings
}

private data class Choices(val page: Int, val servings: Double?, val units: UnitSystem?, val checked: Set<String>, val finished: Boolean)

/**
 * Cooking mode (CK-1…11). The step, ticks, servings and units live in saved state, so they survive rotation, process
 * death and switching apps (CK-10), and go with the page: leaving the recipe returns to the defaults (CK-8).
 */
@HiltViewModel
class CookingViewModel @Inject constructor(
    private val recipes: RecipeRepository,
    private val settings: SettingsRepository,
    private val record: CookingRecord,
    private val timers: TimerEngine,
    private val alarms: TimerAlarms,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val recipeId: String = checkNotNull(savedState[ARG_RECIPE_ID])

    private val page = savedState.getStateFlow(KEY_PAGE, savedState.get<Int>(ARG_STEP)?.let { it + 1 } ?: 0)
    /** Starts at what the recipe page showed (Phase 4.6); without it, at the recipe's saved default or its own number. */
    private val servings = savedState.getStateFlow(KEY_SERVINGS, savedState.get<String>(ARG_SERVINGS)?.toDoubleOrNull())
    private val units = savedState.getStateFlow<UnitSystem?>(KEY_UNITS, null)
    private val checked = savedState.getStateFlow(KEY_CHECKED, ArrayList<String>())
    private val finished = savedState.getStateFlow(KEY_FINISHED, false)

    private val choices = combine(page, servings, units, checked, finished) { p, s, u, c, f -> Choices(p, s, u, c.toSet(), f) }

    private val defaultUnits = settings.settings.map { it.units ?: UnitSystem.METRIC }

    /**
     * Apart from the rest, so turning a page doesn't work out every line again. One value, so the lines on screen always
     * belong to the recipe on screen. Worked out off the main thread: a long recipe's lines and steps take a moment,
     * and the screen shows its loading line meanwhile (8.7).
     */
    private val content = combine(recipes.observeRecipe(recipeId), servings, units, defaultUnits) { r, s, u, default ->
        r to if (r == null) CookingContent() else build(r, s ?: r.openingServings, u ?: default)
    }.flowOn(Dispatchers.Default)

    val state: StateFlow<CookingUiState> = combine(content, choices, timers.timers, settings.settings) { (r, c), picked, running, s ->
        val default = s.units ?: UnitSystem.METRIC
        CookingUiState(
            loaded = true,
            recipe = r,
            content = c,
            page = picked.page,
            servings = picked.servings ?: r?.openingServings ?: 1.0,
            units = picked.units ?: default,
            defaultUnits = default,
            checked = picked.checked,
            timers = running,
            keepScreenOn = s.cooking.keepScreenOn,
            useClockApp = s.cooking.useClockApp,
            notificationsAsked = s.notifications.permissionAsked,
            finished = picked.finished,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), CookingUiState())

    fun canRingOnTime(): Boolean = alarms.canRingOnTime()

    fun setPage(value: Int) {
        savedState[KEY_PAGE] = value
    }

    fun setServings(value: Double) {
        savedState[KEY_SERVINGS] = value.coerceIn(ServingScale.MIN, ServingScale.MAX)
    }

    /** Null, or the default again, is back to the Settings default. Settings itself never changes from here. */
    fun setUnits(value: UnitSystem?) {
        savedState[KEY_UNITS] = value?.takeIf { it != state.value.defaultUnits }
    }

    fun setChecked(ingredientId: String, on: Boolean) {
        val now = checked.value.toSet()
        savedState[KEY_CHECKED] = ArrayList(if (on) now + ingredientId else now - ingredientId)
    }

    fun startTimer(request: TimerRequest) = viewModelScope.launch { timers.start(request.label, recipeId, request.stepIndex, request.durationMs) }

    /** A tray button: [action] on one timer. */
    fun onTimer(id: String, action: suspend TimerEngine.(String) -> Unit) = viewModelScope.launch { timers.action(id) }

    fun restoreTimer(timer: KitchenTimer) = viewModelScope.launch { timers.restore(timer) }

    fun notificationsAsked() = viewModelScope.launch {
        settings.update { it.copy(notifications = it.notifications.copy(permissionAsked = true)) }
    }

    /**
     * Records the date, once, however the button is tapped (CK-11). With "Unpin after cooking" on (LIB-13), a pinned
     * recipe leaves the top of the Library and [onUnpinned] gets the Undo.
     */
    fun done(note: String?, onUnpinned: (undo: suspend () -> Unit) -> Unit = {}) = viewModelScope.launch {
        if (finished.value) return@launch
        savedState[KEY_FINISHED] = true
        record.markCooked(recipeId, note)
        if (!settings.settings.first().cooking.unpinAfterCooking) return@launch
        val was = recipes.unpin(listOf(recipeId))
        if (was.isNotEmpty()) onUnpinned { recipes.restorePins(was) }
    }

    fun rate(rating: Rating?) = viewModelScope.launch { record.setRating(recipeId, rating) }

    companion object {
        /** Route arguments of `CookingDestination`. */
        const val ARG_RECIPE_ID = "recipeId"
        const val ARG_STEP = "step"
        const val ARG_SERVINGS = "servings"

        private const val KEY_PAGE = "page"
        private const val KEY_SERVINGS = "chosenServings"
        private const val KEY_UNITS = "units"
        private const val KEY_CHECKED = "checked"
        private const val KEY_FINISHED = "finished"
        private const val STOP_TIMEOUT_MS = 5_000L
        private const val MS_PER_SECOND = 1_000L

        /** Pure, so a test can check it without a database. */
        fun build(recipe: Recipe, servings: Double, units: UnitSystem): CookingContent {
            val factor = Scaler.factor(recipe.servings, servings)
            val mentions = StepIngredients.matcher(recipe.ingredients.map { it.originalText })
            val steps = recipe.steps.mapIndexed { index, step ->
                val mentioned = mentions(step.text).map { recipe.ingredients[it].id }
                val parts = StepParts.split(step.text, units)
                // The step's own words win: a source's timer only adds a chip where they name no time (Phase 8.17).
                val source = step.timerSeconds?.takeIf { it > 0 && parts.none { p -> p is StepPart.Duration } }?.let { it * MS_PER_SECOND }
                CookStep(index, step.sectionLabel, parts, mentioned, source)
            }
            return CookingContent(
                lines = recipe.ingredients.associate { it.id to CookingLines.line(it, factor, units) },
                steps = steps,
                needed = steps.flatMap { s ->
                    s.durations.map { NeededTimer(it.span.lowMs, it.span.name) } + listOfNotNull(s.sourceTimerMs?.let { NeededTimer(it, null) })
                },
            )
        }
    }
}
