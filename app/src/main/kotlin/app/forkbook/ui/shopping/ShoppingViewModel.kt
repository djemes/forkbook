package app.forkbook.ui.shopping

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.data.shopping.ShoppingRepository
import app.forkbook.core.domain.shopping.ShoppingListModel
import app.forkbook.core.domain.shopping.ShoppingRow
import app.forkbook.core.domain.shopping.ShoppingRows
import app.forkbook.core.model.Aisle
import app.forkbook.core.model.ShoppingItem
import app.forkbook.core.model.ShoppingView
import app.forkbook.core.model.UnitSystem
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
import java.util.Locale
import javax.inject.Inject

data class ShoppingUiState(
    val loaded: Boolean = false,
    val list: ShoppingListModel = ShoppingListModel(),
    /** Long-pressed rows by key, only those still on the list. */
    val selection: Set<String> = emptySet(),
    val view: ShoppingView = ShoppingView.BY_AISLE,
    val cartCollapsed: Boolean = false,
) {
    val rows: List<ShoppingRow> get() = list.rows
    val isEmpty: Boolean get() = list.isEmpty
    val isSelecting: Boolean get() = selection.isNotEmpty()
    val anyChecked: Boolean get() = list.inCart.isNotEmpty()
    val selectedRows: List<ShoppingRow> get() = rows.filter { it.key in selection }

    /** Edit shows in the selection bar while exactly one row of one item is selected. */
    val editable: ShoppingItem? get() = selectedRows.singleOrNull()?.items?.singleOrNull()

    /** Merge joins two rows or more; Split separates one row that holds more than one name or recipe. */
    val canMerge: Boolean get() = selection.size > 1
    val splittable: ShoppingRow? get() = selectedRows.singleOrNull()?.takeIf { it.canSplit }
}

/** What the page says after an action: what was taken off the list, with Undo, or what changed. */
sealed interface ShoppingEvent {
    data class Deleted(val items: List<ShoppingItem>, val name: String?) : ShoppingEvent

    data class Cleared(val items: List<ShoppingItem>) : ShoppingEvent

    data class ClearedAll(val items: List<ShoppingItem>) : ShoppingEvent

    data class RecipeRemoved(val items: List<ShoppingItem>, val title: String) : ShoppingEvent

    data class Moved(val aisle: Aisle) : ShoppingEvent

    data class Merged(val name: String) : ShoppingEvent

    data class Split(val name: String) : ShoppingEvent
}

/**
 * The shopping list (SHOP-2, Phase 8.17): rows merged from every recipe and typed item. Check off, add, edit, delete
 * with Undo, Merge and Split, a recipe's chip, clear checked, long-press to select.
 */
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

    private val prefs = settings.settings.map { s ->
        Prefs(s.shoppingView.shown, s.units ?: UnitSystem.forCountry(Locale.getDefault().country), s.pantry.collapsed, s.shoppingCartCollapsed)
    }.distinctUntilChanged()

    private data class Prefs(val view: ShoppingView, val system: UnitSystem, val collapsed: List<String>, val cartCollapsed: Boolean)

    val state: StateFlow<ShoppingUiState> = combine(shopping.items, shopping.rememberedAisles, shopping.rules, prefs, selected) { items, aisles, rules, prefs, picked ->
        val list = ShoppingRows.list(items, ShoppingRows.Options(prefs.view, prefs.system, rules, aisles, prefs.collapsed))
        val keys = list.rows.mapTo(HashSet()) { it.key }
        ShoppingUiState(
            loaded = true,
            list = list,
            selection = picked.filterTo(LinkedHashSet()) { it in keys },
            view = prefs.view,
            cartCollapsed = prefs.cartCollapsed,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ShoppingUiState())

    /** By aisle or A to Z; kept for next time. */
    fun setView(view: ShoppingView) = viewModelScope.launch { settings.update { it.copy(shoppingView = view) } }

    fun setCartCollapsed(collapsed: Boolean) = viewModelScope.launch { settings.update { it.copy(shoppingCartCollapsed = collapsed) } }

    /** "Move to aisle": the selected foods go there now and next time (remembered by name). */
    fun moveSelected(aisle: Aisle) {
        val keys = state.value.selectedRows.map { it.nameKey }
        clearSelection()
        viewModelScope.launch {
            shopping.moveToAisle(keys, aisle)
            events.send(ShoppingEvent.Moved(aisle))
        }
    }

    /** A tap ticks the whole row: every item in it. */
    fun setChecked(row: ShoppingRow, checked: Boolean) = viewModelScope.launch { shopping.setChecked(row.ids, checked) }

    fun add(text: String) = viewModelScope.launch { shopping.addText(text) }

    fun edit(id: String, text: String) = viewModelScope.launch {
        shopping.edit(id, text)
        clearSelection()
    }

    /** Swipe: the row's items go, with Undo. */
    fun delete(row: ShoppingRow) = viewModelScope.launch {
        val gone = shopping.delete(row.ids)
        if (gone.isNotEmpty()) events.send(ShoppingEvent.Deleted(gone, row.name))
    }

    fun deleteSelected() {
        val ids = state.value.selectedRows.flatMap { it.ids }
        clearSelection()
        viewModelScope.launch {
            val gone = shopping.delete(ids)
            if (gone.isNotEmpty()) events.send(ShoppingEvent.Deleted(gone, null))
        }
    }

    fun mergeSelected() {
        val rows = state.value.selectedRows
        if (rows.size < 2) return
        clearSelection()
        viewModelScope.launch {
            shopping.merge(rows)
            events.send(ShoppingEvent.Merged(rows.first().name))
        }
    }

    fun splitSelected() {
        val row = state.value.splittable ?: return
        clearSelection()
        viewModelScope.launch {
            shopping.split(row)
            events.send(ShoppingEvent.Split(row.name))
        }
    }

    /** A recipe chip's ×: only its items go, with Undo. */
    fun removeRecipe(key: String, title: String) = viewModelScope.launch {
        val gone = shopping.removeRecipe(key)
        if (gone.isNotEmpty()) events.send(ShoppingEvent.RecipeRemoved(gone, title))
    }

    /** "Clear checked items", with Undo. */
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

    fun toggleSelected(key: String) {
        val now = selected.value
        savedState[KEY_SELECTION] = ArrayList(if (key in now) now - key else now + key)
    }

    fun clearSelection() {
        savedState[KEY_SELECTION] = ArrayList<String>()
    }

    private companion object {
        const val KEY_SELECTION = "selection"
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
