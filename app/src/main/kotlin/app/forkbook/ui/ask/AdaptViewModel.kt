package app.forkbook.ui.ask

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.core.data.ai.AiRepository
import app.forkbook.core.data.image.CoverImageStore
import app.forkbook.core.data.imports.ImportIntake
import app.forkbook.core.data.recipe.RecipeRepository
import app.forkbook.core.data.settings.ConsentRepository
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.model.AdaptGoal
import app.forkbook.core.model.AdaptPreset
import app.forkbook.core.model.AiProfile
import app.forkbook.core.model.AiRecipient
import app.forkbook.core.model.MealTargets
import app.forkbook.core.model.RecipeAim
import app.forkbook.core.network.ai.AdaptRecipeTask
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The Adapt sheet while it's open (DSC-5): the recipe, the goal picked, and what that goal needs typed. [kcal] is the
 * calorie target in kcal, already converted from kJ when the user reads kJ (CLAUDE.md rule 13).
 */
data class AdaptUiState(
    val recipeId: String,
    val title: String,
    val preset: AdaptPreset? = null,
    val have: String = "",
    val ownWords: String = "",
    val kcal: Double? = null,
    val aiEnabled: Boolean = true,
    /** At least one enabled AI service exists. */
    val hasProfile: Boolean = true,
    /** No enabled service may receive recipes yet: the first in the order, asked when Adapt is tapped. */
    val needsPermission: AiProfile? = null,
    /** The permission sheet is showing in the Adapt sheet's place. */
    val asking: Boolean = false,
    val submitting: Boolean = false,
) {
    /** An AI can adapt this; otherwise the sheet explains AI instead. */
    val aiReady: Boolean get() = aiEnabled && hasProfile

    val goal: AdaptGoal? get() = when (preset) {
        null -> null
        AdaptPreset.USE_WHAT_I_HAVE -> have.takeIf { it.isNotBlank() }?.let { AdaptGoal(preset, it.trim()) }
        AdaptPreset.OWN_WORDS -> ownWords.takeIf { it.isNotBlank() }?.let { AdaptGoal(preset, it.trim()) }
        AdaptPreset.CALORIE_TARGET -> kcal?.takeIf { it in MIN_KCAL..MAX_KCAL }?.let { AdaptGoal(preset) }
        else -> AdaptGoal(preset)
    }

    /** Only a calorie target is a number the AI gets, and it goes as a meal target (rule 4). */
    val aim: RecipeAim? get() = kcal.takeIf { preset == AdaptPreset.CALORIE_TARGET }?.let { RecipeAim(MealTargets(kcalMax = it)) }

    val canAdapt: Boolean get() = goal != null && aiReady && !submitting

    companion object {
        const val MAX_WORDS = AdaptRecipeTask.MAX_WORDS
        const val MIN_KCAL = 50.0
        const val MAX_KCAL = 5_000.0
    }
}

sealed interface AdaptEvent {
    /** Queued: Imports shows its status card. */
    data object Queued : AdaptEvent
}

/**
 * "Adapt…" on a recipe (DSC-5): the goal is picked here, and the request is queued as an import, so it gets the status
 * card, waits for a connection or a limit, and ends in review. Nothing goes until the user taps Adapt (CLAUDE.md rule 3),
 * and before the first send to a service, its permission is asked (rule 4).
 */
@HiltViewModel
class AdaptViewModel @Inject constructor(
    ai: AiRepository,
    private val settings: SettingsRepository,
    private val consent: ConsentRepository,
    private val recipes: RecipeRepository,
    private val covers: CoverImageStore,
    private val intake: ImportIntake,
) : ViewModel() {

    private val form = MutableStateFlow<AdaptUiState?>(null)
    private val events = Channel<AdaptEvent>(Channel.BUFFERED)
    val event: Flow<AdaptEvent> = events.receiveAsFlow()

    /** Null while the sheet is closed. */
    val state: StateFlow<AdaptUiState?> = combine(form, ai.profiles, settings.settings, consent.aiConsents) { f, profiles, app, consents ->
        val enabled = profiles.map { it.profile }.filter { it.enabled }.sortedBy { it.order }
        f?.copy(
            aiEnabled = app.ai.enabled,
            hasProfile = enabled.isNotEmpty(),
            needsPermission = enabled.firstOrNull().takeIf { enabled.none { AiRecipient.of(it) in consents } },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** [preset]: the goal already picked, for "Make a lighter version" (LIB-17). */
    fun open(recipeId: String, title: String, preset: AdaptPreset? = null) {
        form.value = AdaptUiState(recipeId, title, preset)
    }

    fun close() {
        form.value = null
    }

    fun pick(preset: AdaptPreset) = form.update { it?.copy(preset = preset) }

    fun setHave(text: String) = form.update { it?.copy(have = text.take(AdaptUiState.MAX_WORDS)) }

    fun setOwnWords(text: String) = form.update { it?.copy(ownWords = text.take(AdaptUiState.MAX_WORDS)) }

    /** The calorie target in kcal; null while the field doesn't hold a number. */
    fun setKcal(kcal: Double?) = form.update { it?.copy(kcal = kcal) }

    fun turnOnAi() = viewModelScope.launch { settings.update { it.copy(ai = it.ai.copy(enabled = true)) } }

    /** "Adapt": the permission first when no service has it yet, then queued. */
    fun adapt() {
        val s = state.value ?: return
        if (!s.canAdapt) return
        if (s.needsPermission != null) {
            form.update { it?.copy(asking = true) }
            return
        }
        queue(s)
    }

    /** "Allow" on the permission sheet: recorded for that service, then the request is queued. */
    fun allow() {
        val s = state.value ?: return
        s.needsPermission?.let { consent.allowAi(AiRecipient.of(it)) }
        form.update { it?.copy(asking = false) }
        queue(s)
    }

    /** "Not now" on the permission sheet: back to the Adapt sheet, nothing sent. */
    fun notNow() = form.update { it?.copy(asking = false) }

    private fun queue(s: AdaptUiState) {
        val goal = s.goal ?: return
        form.update { it?.copy(submitting = true) }
        viewModelScope.launch {
            val recipe = recipes.get(s.recipeId)
            if (recipe != null) {
                // The draft gets its own copy of the cover: discarding it never touches the original's picture.
                val cover = recipe.coverImagePath?.let { covers.copy(it) }
                intake.addAdapt(recipe, goal, s.aim, cover)
            }
            // The sheet goes first, so it doesn't sit over Imports while the page changes.
            close()
            if (recipe != null) events.send(AdaptEvent.Queued)
        }
    }
}
