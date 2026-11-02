package app.forkbook.ui.ask

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.core.data.ai.AiRepository
import app.forkbook.core.data.imports.ImportIntake
import app.forkbook.core.data.settings.ConsentRepository
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.domain.ask.AskParser
import app.forkbook.core.domain.ask.aim
import app.forkbook.core.model.AiProfile
import app.forkbook.core.model.AiRecipient
import app.forkbook.core.model.MealTargetWords
import app.forkbook.core.model.RecipeAim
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

/** The Write page (DSC-4), Forkcast's Describe: one field, one button. */
data class WriteUiState(
    val loaded: Boolean = false,
    val text: String = "",
    val aiEnabled: Boolean = true,
    /** At least one enabled AI service exists. */
    val hasProfile: Boolean = false,
    /** No enabled service may receive recipes yet: the first in the order, asked before the field shows (Forkcast's way). */
    val askPermission: AiProfile? = null,
    val submitting: Boolean = false,
    /** What Ask's words mean without a number (Settings › Meal targets). */
    val words: MealTargetWords = MealTargetWords(),
) {
    /** An AI can write this; otherwise the page explains AI instead. */
    val aiReady: Boolean get() = aiEnabled && hasProfile

    /** What the words ask a recipe to meet, read by the Ask bar's rules, sent as fields (planning/ARCHITECTURE.md §7). */
    val aim: RecipeAim get() = AskParser.parse(text, words).aim

    val canWrite: Boolean get() = text.isNotBlank() && aiReady && askPermission == null && !submitting

    companion object {
        const val MAX_TEXT = 500
    }
}

sealed interface WriteEvent {
    /** Queued: Imports shows its status card. */
    data object Queued : WriteEvent
}

@HiltViewModel
class WriteRecipeViewModel @Inject constructor(
    savedState: SavedStateHandle,
    ai: AiRepository,
    private val settings: SettingsRepository,
    private val consent: ConsentRepository,
    private val intake: ImportIntake,
) : ViewModel() {

    private val draft = MutableStateFlow(WriteUiState(text = savedState.get<String>(ARG_TEXT).orEmpty().take(WriteUiState.MAX_TEXT)))
    private val events = Channel<WriteEvent>(Channel.BUFFERED)
    val event: Flow<WriteEvent> = events.receiveAsFlow()

    val state: StateFlow<WriteUiState> = combine(draft, ai.profiles, settings.settings, consent.aiConsents) { d, profiles, app, consents ->
        val enabled = profiles.map { it.profile }.filter { it.enabled }.sortedBy { it.order }
        d.copy(
            loaded = true,
            aiEnabled = app.ai.enabled,
            words = app.mealTargets,
            hasProfile = enabled.isNotEmpty(),
            askPermission = enabled.firstOrNull().takeIf { enabled.none { AiRecipient.of(it) in consents } },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), draft.value)

    fun setText(text: String) = draft.update { it.copy(text = text.take(WriteUiState.MAX_TEXT)) }

    fun turnOnAi() = viewModelScope.launch { settings.update { it.copy(ai = it.ai.copy(enabled = true)) } }

    fun allowAi() {
        state.value.askPermission?.let { consent.allowAi(AiRecipient.of(it)) }
    }

    /** "Write": queued as a recipe to write, in the app's [language]. Nothing is sent until the queue runs it. */
    fun write(language: String?) {
        val s = state.value
        if (!s.canWrite) return
        draft.update { it.copy(submitting = true) }
        viewModelScope.launch {
            intake.addWrite(s.text, s.aim, language)
            events.send(WriteEvent.Queued)
        }
    }

    companion object {
        const val ARG_TEXT = "text"
        private const val STOP_TIMEOUT_MS = 5_000L
    }
}
