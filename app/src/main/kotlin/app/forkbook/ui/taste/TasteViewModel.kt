package app.forkbook.ui.taste

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.R
import app.forkbook.core.data.taste.TasteRepository
import app.forkbook.core.model.TasteKind
import app.forkbook.core.model.TasteOrigin
import app.forkbook.core.model.TasteRule
import app.forkbook.core.model.TasteState
import app.forkbook.ui.plan.PlanEvent
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class TasteUiState(val loaded: Boolean = false, val rules: List<TasteRule> = emptyList()) {
    val questions: List<TasteRule> get() = rules.filter { it.state == TasteState.SUGGESTED }

    /** What the user said yes to. */
    val noticed: List<TasteRule> get() = rules.filter { it.state == TasteState.ACTIVE && it.origin == TasteOrigin.LEARNED }

    /** What the user set themself. */
    fun own(kind: TasteKind): List<TasteRule> = rules.filter { it.state == TasteState.ACTIVE && it.origin == TasteOrigin.USER && it.kind == kind }
}

/** "Your taste" (PLAN-16, PLAN-19): everything Forkbook goes by, and a way to take each of it off. */
@HiltViewModel
class TasteViewModel @Inject constructor(private val taste: TasteRepository) : ViewModel() {
    private val events = Channel<PlanEvent>(Channel.BUFFERED)
    val event: Flow<PlanEvent> = events.receiveAsFlow()

    val state: StateFlow<TasteUiState> = taste.rules.map { TasteUiState(true, it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), TasteUiState())

    fun set(rule: TasteRule) = viewModelScope.launch { taste.set(rule) }

    fun remove(rule: TasteRule) = viewModelScope.launch {
        taste.remove(rule)
        val back: () -> Unit = { viewModelScope.launch { if (rule.origin == TasteOrigin.LEARNED) taste.answer(rule, yes = true) else taste.set(rule) } }
        events.send(PlanEvent(takeBack = back) { res, _ -> res.getString(R.string.taste_removed) })
    }

    fun answer(rule: TasteRule, yes: Boolean) = viewModelScope.launch {
        taste.answer(rule, yes)
        events.send(PlanEvent(takeBack = { viewModelScope.launch { taste.ask(rule) } }) { res, _ -> res.getString(if (yes) R.string.taste_yes_done else R.string.taste_no_done) })
    }

    fun forget() = viewModelScope.launch {
        val gone = taste.forget()
        events.send(PlanEvent(takeBack = { viewModelScope.launch { taste.restore(gone) } }) { res, _ -> res.getString(R.string.taste_forgotten) })
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
