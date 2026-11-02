package app.forkbook.ui.ask

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.core.data.ai.AiRun
import app.forkbook.core.data.ai.AiTasks
import app.forkbook.core.data.imports.ImportIntake
import app.forkbook.core.data.settings.ConsentRepository
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.domain.ask.AskParser
import app.forkbook.core.domain.ask.aim
import app.forkbook.core.model.AiProfile
import app.forkbook.core.model.AiRecipient
import app.forkbook.core.model.MealTargetWords
import app.forkbook.core.model.RecipeAim
import app.forkbook.core.network.ai.AiError
import app.forkbook.core.network.ai.IdeasInput
import app.forkbook.core.network.ai.RecipeIdea
import app.forkbook.core.network.ai.SuggestIdeasTask
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Where "Get ideas" is (DSC-3). */
sealed interface IdeasPhase {
    /** The request is out; [service] is who's being asked, once known. */
    data class Asking(val service: String? = null) : IdeasPhase

    data class Ready(val ideas: List<RecipeIdea>, val service: String?) : IdeasPhase

    /** No service answered: [error] says why, in the AI's words for it; [service] is the last one tried. */
    data class Failed(val error: AiError?, val service: String?) : IdeasPhase

    /** No AI can answer: [off] means AI help was turned off on purpose (Forkcast's AiOptional). */
    data class NotReady(val off: Boolean) : IdeasPhase
}

/** The Ideas sheet, while it's open: the request as typed, what it's aimed at, and where the call is. */
data class IdeasUiState(val request: String, val aim: RecipeAim, val language: String?, val phase: IdeasPhase)

sealed interface IdeasEvent {
    /** "Write this recipe" queued it: Imports shows it. */
    data class Writing(val name: String) : IdeasEvent
}

/**
 * "Get ideas" (DSC-3): one call on the user's tap (CLAUDE.md rule 3), with the request's targets as fields, answered
 * from the cache when asked before. Permission is asked first, as everywhere (rule 4). "Write this recipe" queues the
 * idea as a recipe to write (DSC-4).
 */
@HiltViewModel
class IdeasViewModel @Inject constructor(
    private val ai: AiTasks,
    private val settings: SettingsRepository,
    private val consent: ConsentRepository,
    private val intake: ImportIntake,
) : ViewModel() {

    private val _state = MutableStateFlow<IdeasUiState?>(null)

    /** What Ask's words mean without a number (Settings › Meal targets), read before the sheet can open. */
    private val words = settings.settings.map { it.mealTargets }.stateIn(viewModelScope, SharingStarted.Eagerly, MealTargetWords())

    /** Null while the sheet is closed. */
    val state: StateFlow<IdeasUiState?> = _state.asStateFlow()

    private val _consent = MutableStateFlow<AiProfile?>(null)

    /** The service to ask permission for before the request goes, while that's asked. */
    val askConsent: StateFlow<AiProfile?> = _consent.asStateFlow()

    private val events = Channel<IdeasEvent>(Channel.BUFFERED)
    val event = events.receiveAsFlow()

    private var running: Job? = null

    /** Opens the sheet for what the Ask bar holds, in the app's [language] (a BCP-47 tag). */
    fun open(request: String, language: String?) {
        val text = request.trim()
        if (text.isEmpty()) return
        _state.value = IdeasUiState(text, AskParser.parse(text, words.value).aim, language, IdeasPhase.Asking())
        ask()
    }

    fun retry() {
        if (_state.value == null) return
        _state.update { it?.copy(phase = IdeasPhase.Asking()) }
        ask()
    }

    /** "Allow" on the permission sheet: recorded for that service, then the request goes. */
    fun allow() {
        val profile = _consent.value ?: return
        _consent.value = null
        consent.allowAi(AiRecipient.of(profile))
        retry()
    }

    /** "Turn on" on the AI-is-off explainer. */
    fun turnOn() = viewModelScope.launch {
        settings.update { it.copy(ai = it.ai.copy(enabled = true)) }
        retry()
    }

    fun close() {
        running?.cancel()
        _consent.value = null
        _state.value = null
    }

    /** "Write this recipe": the idea, with the request's targets and language, as a recipe to write. */
    fun write(idea: RecipeIdea) {
        val current = _state.value ?: return
        viewModelScope.launch {
            val request = listOfNotNull(idea.name, idea.why).joinToString(REQUEST_SEPARATOR)
            intake.addWrite(request, current.aim, current.language)
            close()
            events.send(IdeasEvent.Writing(idea.name))
        }
    }

    private fun ask() {
        val current = _state.value ?: return
        running?.cancel()
        running = viewModelScope.launch {
            val input = IdeasInput(current.request, current.aim.targets, current.aim.maxMinutes, current.language)
            val run = ai.run(SuggestIdeasTask, input, onAttempt = { p -> phase(IdeasPhase.Asking(p.name)) })
            when (run) {
                is AiRun.Answered -> phase(IdeasPhase.Ready(run.value, run.profile?.name ?: run.model))
                AiRun.Off -> phase(IdeasPhase.NotReady(off = true))
                AiRun.NotSetUp -> phase(IdeasPhase.NotReady(off = false))
                is AiRun.NeedsConsent -> {
                    // The permission sheet takes the Ideas sheet's place until the user answers.
                    _consent.value = run.profile
                    _state.value = current.copy(phase = IdeasPhase.Asking())
                }
                is AiRun.Failed -> {
                    val error = run.outcome.finalError
                    val service = run.outcome.attempts.lastOrNull { it.error === error }?.profile?.name
                    phase(IdeasPhase.Failed(error, service))
                }
            }
        }
    }

    private fun phase(phase: IdeasPhase) = _state.update { it?.copy(phase = phase) }

    private companion object {
        /** Between an idea's name and why it fits, in the request the writer gets: "Thai basil chicken. Lean and quick." */
        const val REQUEST_SEPARATOR = ". "
    }
}
