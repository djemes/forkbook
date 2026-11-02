package app.forkbook.ui.shopping

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.core.data.shopping.ShoppingRepository
import app.forkbook.core.domain.shopping.Shopping
import app.forkbook.core.domain.shopping.ShoppingGroup
import app.forkbook.core.model.ShoppingItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ShoppingUiState(
    val loaded: Boolean = false,
    val groups: List<ShoppingGroup> = emptyList(),
    /** Long-pressed items, only those still on the list. */
    val selection: Set<String> = emptySet(),
) {
    val items: List<ShoppingItem> get() = groups.flatMap { it.items }
    val isEmpty: Boolean get() = groups.isEmpty()
    val isSelecting: Boolean get() = selection.isNotEmpty()
    val anyChecked: Boolean get() = groups.any { group -> group.items.any { it.checked } }

    /** Edit shows in the selection bar while exactly one item is selected. */
    val editable: ShoppingItem? get() = selection.singleOrNull()?.let { id -> items.firstOrNull { it.id == id } }
}

/** What was just taken off the list, while its Undo is offered. */
sealed interface ShoppingEvent {
    val items: List<ShoppingItem>

    data class Deleted(override val items: List<ShoppingItem>) : ShoppingEvent

    data class Cleared(override val items: List<ShoppingItem>) : ShoppingEvent
}

/** The shopping list (SHOP-2): check off, add, edit, delete with Undo, clear checked, long-press to select. */
@HiltViewModel
class ShoppingViewModel @Inject constructor(
    private val shopping: ShoppingRepository,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val selected = savedState.getStateFlow(KEY_SELECTION, ArrayList<String>())
    private val events = Channel<ShoppingEvent>(Channel.BUFFERED)
    val event: Flow<ShoppingEvent> = events.receiveAsFlow()

    val state: StateFlow<ShoppingUiState> = combine(shopping.items, selected) { items, picked ->
        val ids = items.mapTo(HashSet()) { it.id }
        ShoppingUiState(loaded = true, groups = Shopping.groups(items), selection = picked.filterTo(LinkedHashSet()) { it in ids })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ShoppingUiState())

    fun setChecked(id: String, checked: Boolean) = viewModelScope.launch { shopping.setChecked(id, checked) }

    fun add(text: String) = viewModelScope.launch { shopping.addText(text) }

    fun edit(id: String, text: String) = viewModelScope.launch {
        shopping.edit(id, text)
        clearSelection()
    }

    fun delete(id: String) = deleteAll(listOf(id))

    fun deleteSelected() {
        val ids = state.value.selection.toList()
        clearSelection()
        deleteAll(ids)
    }

    private fun deleteAll(ids: List<String>) = viewModelScope.launch {
        val gone = shopping.delete(ids)
        if (gone.isNotEmpty()) events.send(ShoppingEvent.Deleted(gone))
    }

    /** "Clear checked", with Undo. */
    fun clearChecked() = viewModelScope.launch {
        val gone = shopping.clearChecked()
        if (gone.isNotEmpty()) events.send(ShoppingEvent.Cleared(gone))
    }

    fun undo(items: List<ShoppingItem>) = viewModelScope.launch { shopping.restore(items) }

    fun toggleSelected(id: String) {
        val now = selected.value
        savedState[KEY_SELECTION] = ArrayList(if (id in now) now - id else now + id)
    }

    fun clearSelection() {
        savedState[KEY_SELECTION] = ArrayList<String>()
    }

    private companion object {
        const val KEY_SELECTION = "selection"
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
