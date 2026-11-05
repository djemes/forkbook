package app.forkbook.ui.shopping

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.data.shopping.ShoppingRepository
import app.forkbook.core.domain.shopping.Shopping
import app.forkbook.core.domain.shopping.ShoppingGroup
import app.forkbook.core.model.Aisle
import app.forkbook.core.model.ShoppingItem
import app.forkbook.core.model.ShoppingView
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ShoppingUiState(
    val loaded: Boolean = false,
    val groups: List<ShoppingGroup> = emptyList(),
    /** Long-pressed items, only those still on the list. */
    val selection: Set<String> = emptySet(),
    val view: ShoppingView = ShoppingView.BY_RECIPE,
) {
    val items: List<ShoppingItem> get() = groups.flatMap { it.items }
    val isEmpty: Boolean get() = groups.isEmpty()
    val isSelecting: Boolean get() = selection.isNotEmpty()
    val anyChecked: Boolean get() = groups.any { group -> group.items.any { it.checked } }

    /** Edit shows in the selection bar while exactly one item is selected. */
    val editable: ShoppingItem? get() = selection.singleOrNull()?.let { id -> items.firstOrNull { it.id == id } }
}

/** What the page says after an action: what was taken off the list, with Undo, or where items were moved. */
sealed interface ShoppingEvent {
    data class Deleted(val items: List<ShoppingItem>) : ShoppingEvent

    data class Cleared(val items: List<ShoppingItem>) : ShoppingEvent

    data class ClearedAll(val items: List<ShoppingItem>) : ShoppingEvent

    data class Moved(val aisle: Aisle) : ShoppingEvent
}

/** The shopping list (SHOP-2): check off, add, edit, delete with Undo, clear checked, long-press to select. */
@HiltViewModel
@Suppress("TooManyFunctions") // One function per thing the list does.
class ShoppingViewModel @Inject constructor(
    private val shopping: ShoppingRepository,
    private val settings: SettingsRepository,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val selected = savedState.getStateFlow(KEY_SELECTION, ArrayList<String>())
    private val events = Channel<ShoppingEvent>(Channel.BUFFERED)
    val event: Flow<ShoppingEvent> = events.receiveAsFlow()

    private val view = settings.settings.map { it.shoppingView }.distinctUntilChanged()

    val state: StateFlow<ShoppingUiState> = combine(shopping.items, shopping.rememberedAisles, view, selected) { items, aisles, view, picked ->
        val ids = items.mapTo(HashSet()) { it.id }
        ShoppingUiState(
            loaded = true,
            groups = Shopping.groups(items, view, aisles),
            selection = picked.filterTo(LinkedHashSet()) { it in ids },
            view = view,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ShoppingUiState())

    /** By recipe, By aisle, A to Z or Order added; kept for next time. */
    fun setView(view: ShoppingView) = viewModelScope.launch { settings.update { it.copy(shoppingView = view) } }

    /** "Move to aisle": the selected foods go there now and next time (remembered by name). */
    fun moveSelected(aisle: Aisle) {
        val ids = state.value.selection.toList()
        clearSelection()
        viewModelScope.launch {
            shopping.moveToAisle(ids, aisle)
            events.send(ShoppingEvent.Moved(aisle))
        }
    }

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

    /** "Clear all", after its confirmation, with Undo (8.7). */
    fun clearAll() = viewModelScope.launch {
        clearSelection()
        val gone = shopping.clearAll()
        if (gone.isNotEmpty()) events.send(ShoppingEvent.ClearedAll(gone))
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
