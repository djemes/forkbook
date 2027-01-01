package app.forkbook.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.core.data.nutrition.AiIngredientMatcher
import app.forkbook.core.data.nutrition.AiMatchResult
import app.forkbook.core.data.settings.ConsentRepository
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.model.AiProfile
import app.forkbook.core.model.AiRecipient
import app.forkbook.core.network.ai.AiError
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Where "Let AI match the rest" is, on the nutrition panel (NUT-9). */
data class AiMatchUi(
    val running: Boolean = false,
    /** No service answered. */
    val failure: Failure? = null,
    /** AI isn't set up, or (true) was turned off on purpose: the sheet that explains AI. Null is closed. */
    val explainOff: Boolean? = null,
    /** The service to ask permission for first. */
    val askConsent: AiProfile? = null,
) {
    data class Failure(val error: AiError?, val service: String?)
}

/** [counted] of [asked] lines count now. */
data class AiMatched(val counted: Int, val asked: Int)

/**
 * "Let AI match the rest" on a recipe's page: one request on the user's tap (CLAUDE.md rule 3), with the same permission
 * and explainer as Get ideas (rule 4).
 */
@HiltViewModel(assistedFactory = AiMatchViewModel.Factory::class)
class AiMatchViewModel @AssistedInject constructor(
    @Assisted private val recipeId: String,
    private val matcher: AiIngredientMatcher,
    private val consent: ConsentRepository,
    private val settings: SettingsRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(AiMatchUi())
    val state: StateFlow<AiMatchUi> = _state.asStateFlow()

    private val events = Channel<AiMatched>(Channel.BUFFERED)
    val event = events.receiveAsFlow()

    fun match() {
        if (_state.value.running) return
        _state.value = AiMatchUi(running = true)
        viewModelScope.launch {
            when (val result = matcher.match(recipeId)) {
                is AiMatchResult.Done -> {
                    _state.value = AiMatchUi()
                    events.send(AiMatched(result.counted, result.asked))
                }
                is AiMatchResult.NotReady -> _state.value = AiMatchUi(explainOff = result.off)
                is AiMatchResult.NeedsConsent -> _state.value = AiMatchUi(askConsent = result.profile)
                is AiMatchResult.Failed -> _state.value = AiMatchUi(failure = AiMatchUi.Failure(result.error, result.service))
            }
        }
    }

    /** "Allow" on the permission sheet: recorded for that service, then the lines go. */
    fun allow() {
        val profile = _state.value.askConsent ?: return
        consent.allowAi(AiRecipient.of(profile))
        match()
    }

    /** "Turn on" on the AI-is-off explainer. */
    fun turnOn() = viewModelScope.launch {
        settings.update { it.copy(ai = it.ai.copy(enabled = true)) }
        match()
    }

    /** "Not now" on either sheet: nothing was sent. */
    fun dismiss() = _state.update { it.copy(explainOff = null, askConsent = null) }

    @AssistedFactory
    interface Factory {
        fun create(recipeId: String): AiMatchViewModel
    }
}
